package com.store.be_api.payment;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.store.be_api.cart.CartService;
import com.store.be_api.coupon.Coupon;
import com.store.be_api.coupon.CouponRepository;
import com.store.be_api.order.Order;
import com.store.be_api.order.OrderItem;
import com.store.be_api.order.OrderRepository;
import com.store.be_api.order.OrderStatus;
import com.store.be_api.order.OrderStatusHistory;
import com.store.be_api.order.OrderStatusHistoryRepository;
import com.store.be_api.order.PaymentStatus;
import com.store.be_api.order.dto.CheckoutResponse;
import com.store.be_api.order.dto.CheckoutRequest;
import com.store.be_api.user.User;
import com.store.be_api.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PayOSCheckoutService {

    private final TransactionTemplate transactions;
    private final CartService cartService;
    private final CouponRepository couponRepository;
    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository history;
    private final PaymentSessionRepository paymentSessionRepository;
    private final PayOSService payOSService;
    private final PayOSProperties payOSProperties;
    private final InventoryReservationService inventory;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    public PayOSCheckoutService(
            TransactionTemplate transactions,
            CartService cartService,
            CouponRepository couponRepository,
            OrderRepository orderRepository,
            OrderStatusHistoryRepository history,
            PaymentSessionRepository paymentSessionRepository,
            PayOSService payOSService,
            PayOSProperties payOSProperties,
            InventoryReservationService inventory,
            UserRepository userRepository,
            ObjectMapper objectMapper) {
        this.transactions = transactions;
        this.cartService = cartService;
        this.couponRepository = couponRepository;
        this.orderRepository = orderRepository;
        this.history = history;
        this.paymentSessionRepository = paymentSessionRepository;
        this.payOSService = payOSService;
        this.payOSProperties = payOSProperties;
        this.inventory = inventory;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
    }

    private record CheckoutPlan(Order order, List<OrderItem> items, OffsetDateTime expiresAt, String existingUrl) {}

    public record Quote(BigDecimal subtotal, BigDecimal discountAmount, BigDecimal shippingFee, BigDecimal total) {}
    private record Pricing(Quote quote, Coupon coupon) {}

    private Pricing price(List<PaymentSessionItemSnapshot> snapshots, String couponCode) {
        BigDecimal subtotal = snapshots.stream().map(PaymentSessionItemSnapshot::getLineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Coupon coupon = resolveCoupon(couponCode, subtotal);
        BigDecimal total = subtotal.subtract(calculateDiscountAmount(subtotal, coupon)).setScale(0, RoundingMode.HALF_UP);
        if (total.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tổng thanh toán phải lớn hơn 0");
        }
        return new Pricing(new Quote(subtotal, subtotal.subtract(total), BigDecimal.ZERO, total), coupon);
    }

    public Quote preview(Authentication auth, List<UUID> ids, String couponCode) {
        validateSelection(ids);
        return transactions.execute(tx -> price(inventory.lockCartItems(getAuthenticatedUser(auth).getId(),
                Set.copyOf(ids)), couponCode).quote());
    }

    private void validateSelection(List<UUID> productIds) {
        if (productIds == null || productIds.isEmpty() || new HashSet<>(productIds).size() != productIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Danh sách sản phẩm không hợp lệ");
        }
    }

    public CheckoutResponse createCheckout(Authentication authentication, List<UUID> productIds, CheckoutRequest request) {
        validateSelection(productIds);
        boolean cod = "COD".equals(request.getPaymentMethod());
        if (!cod && !"PAYOS".equals(request.getPaymentMethod())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phương thức thanh toán không hợp lệ");
        }
        CheckoutPlan plan = transactions.execute(tx -> prepare(authentication, productIds, request, cod));
        if (cod) return CheckoutResponse.builder().orderId(plan.order().getId()).build();
        long code = plan.order().getPayosOrderCode();
        String url = plan.existingUrl();
        if (url == null) {
            try {
                url = payOSService.createPaymentLink(plan.order(), plan.order().getUser(), plan.items(),
                        plan.expiresAt().toEpochSecond()).checkoutUrl();
            } catch (ResponseStatusException ex) {
                // A timeout may hide a successful request. Only release a definitely rejected link here.
                if (ex.getStatusCode().is4xxClientError()) releaseRejected(code);
                throw ex;
            }
            if (paymentSessionRepository.attachLink(code, url) != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Phiên thanh toán đã kết thúc");
            }
        }
        return CheckoutResponse.builder().checkoutUrl(url).payosOrderCode(code).expiresAt(plan.expiresAt()).build();
    }

    private CheckoutPlan prepare(Authentication authentication, List<UUID> productIds, CheckoutRequest request, boolean cod) {
        String couponCode = request.getCouponCode();
        User user = getAuthenticatedUser(authentication);
        Set<UUID> selected = new HashSet<>(productIds);
        var snapshots = inventory.lockCartItems(user.getId(), selected);
        String key = user.getId() + ":" + UUID.nameUUIDFromBytes(selected.stream().sorted().toList()
                .toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var existing = paymentSessionRepository.findByHoldKey(key).orElse(null);
        if (existing != null) {
            String requested = couponCode == null ? "" : couponCode.trim();
            String held = existing.getCouponCode() == null ? "" : existing.getCouponCode();
            if (cod || !java.util.Objects.equals(request.getDelivery(), existing.getDelivery())
                    || existing.getTotal().compareTo(request.getExpectedTotal()) != 0
                    || existing.getCheckoutUrl() == null || !existing.getExpiresAt().isAfter(OffsetDateTime.now())
                    || !requested.equalsIgnoreCase(held) || !existing.getItemsJson().equals(writeJson(snapshots))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Các sản phẩm này đang được giữ. Vui lòng hoàn tất phiên trước hoặc chờ hết hạn.");
            }
            return new CheckoutPlan(Order.builder().payosOrderCode(existing.getPayosOrderCode()).build(),
                    List.of(), existing.getExpiresAt(), existing.getCheckoutUrl());
        }
        Pricing pricing = price(snapshots, couponCode);
        Quote quote = pricing.quote();
        if (quote.total().compareTo(request.getExpectedTotal()) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tổng tiền đã thay đổi. Vui lòng kiểm tra lại giỏ hàng.");
        }
        inventory.allocate(snapshots, cod);
        Coupon coupon = pricing.coupon();
        if (coupon != null) {
            if (cod) coupon.setQuantity(coupon.getQuantity() - 1);
            else coupon.setReservedQty(coupon.getReservedQty() + 1);
        }
        Order order = Order.builder().id(UUID.randomUUID()).orderCode(buildOrderCode()).user(user)
                .paymentMethod(request.getPaymentMethod()).status(OrderStatus.PREPARING)
                .paymentStatus(PaymentStatus.PENDING).delivery(request.getDelivery())
                .couponId(coupon == null ? null : coupon.getId()).subtotal(quote.subtotal())
                .discountAmount(quote.discountAmount()).shippingFee(quote.shippingFee()).total(quote.total()).build();
        if (cod) {
            saveOrder(order, snapshots);
            return new CheckoutPlan(order, List.of(), null, null);
        }

        UUID sessionId = UUID.randomUUID();
        long payosOrderCode = generatePayOSOrderCode(sessionId);

        order.setPayosOrderCode(payosOrderCode);
        OffsetDateTime expiresAt = OffsetDateTime.now().plusMinutes(15).withNano(0);
        PaymentSession session = PaymentSession.builder()
                .user(user)
                .payosOrderCode(payosOrderCode)
                .delivery(request.getDelivery())
                .holdKey(key)
                .expiresAt(expiresAt)
                .nextCheckAt(expiresAt)
                .paymentMethod("PAYOS")
                .couponId(coupon != null ? coupon.getId() : null)
                .couponCode(coupon != null ? coupon.getCode() : null)
                .subtotal(quote.subtotal())
                .discountAmount(quote.discountAmount())
                .shippingFee(BigDecimal.ZERO)
                .total(quote.total())
                .productIdsJson(writeJson(productIds))
                .itemsJson(writeJson(snapshots))
                .build();
        paymentSessionRepository.save(session);

        return new CheckoutPlan(order, orderItems(order, snapshots), expiresAt, null);
    }

    private void releaseRejected(long code) {
        transactions.executeWithoutResult(tx -> {
            PaymentSession session = paymentSessionRepository.lockByPayosOrderCode(code).orElseThrow();
            if (session.getStatus() == PaymentSessionStatus.PENDING && session.getCheckoutUrl() == null) {
                inventory.settle(session, readSnapshots(session.getItemsJson()), false);
                session.finish(PaymentSessionStatus.CANCELLED);
            }
        });
    }

    public void reconcileExpired(long code, OffsetDateTime now) {
        var summary = paymentSessionRepository.findSummaryByPayosOrderCode(code).orElseThrow();
        if (summary.getStatus() != PaymentSessionStatus.PENDING || summary.getExpiresAt() == null
                || summary.getExpiresAt().isAfter(now)) return;
        cancelUnpaid(code, summary, true);
    }

    public List<PaymentSessionRepository.PendingLink> pendingLinks(Authentication auth) {
        return paymentSessionRepository.pendingLinks(getAuthenticatedUser(auth).getId());
    }

    public Confirmation cancelLink(Authentication auth, long code) {
        var owner = getAuthenticatedUser(auth);
        var summary = paymentSessionRepository.findSummaryByPayosOrderCode(code)
                .filter(s -> owner.getId().equals(s.getUserId()) && s.getExpiresAt() != null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phiên thanh toán"));
        if (summary.getStatus() == PaymentSessionStatus.COMPLETED) return completed(summary.getCompletedOrderId());
        if (summary.getStatus() == PaymentSessionStatus.CANCELLED) return new Confirmation(false, PaymentSessionStatus.CANCELLED, null);
        return cancelUnpaid(code, summary, false);
    }

    private Confirmation cancelUnpaid(long code, PaymentSessionRepository.Summary summary, boolean expired) {
        var details = payOSService.getPayment(code);
        long expected = PayOSService.toAmount(summary.getTotal());
        if ("PENDING".equals(details.status()) && details.orderCode() == code && details.amount() == expected
                && details.amountPaid() == 0 && details.amountRemaining() == expected) {
            details = expired ? payOSService.cancelExpiredLink(code) : payOSService.cancelByCustomer(code);
        }
        return applyResult(code, summary, details);
    }

    public void handleWebhook(PayOSWebhookRequest request) {
        if (request == null || request.getData() == null || request.getSignature() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Du lieu webhook khong hop le");
        }

        if (!isValidWebhook(request.getData(), request.getSignature())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chu ky webhook khong hop le");
        }

        var data = request.getData();
        if (data.getOrderCode() == null || data.getAmount() == null || !"VND".equals(data.getCurrency())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dữ liệu thanh toán không hợp lệ");
        }
        if (!Boolean.TRUE.equals(request.getSuccess()) || !"00".equals(data.getCode())) {
            return; // A failed notification alone cannot cancel a payment.
        }
        paymentSessionRepository.findSummaryByPayosOrderCode(data.getOrderCode()).ifPresent(summary -> {
            if (data.getAmount() != PayOSService.toAmount(summary.getTotal())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Số tiền webhook không khớp");
            }
            var result = verify(data.getOrderCode(), summary);
            if (!result.success()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chờ đối soát PayOS");
            }
        });
    }

    public record Confirmation(boolean success, PaymentSessionStatus status, UUID orderId) {}

    public Confirmation confirmSuccessfulPayment(Authentication authentication, Long code) {
        User user = getAuthenticatedUser(authentication);
        var summary = paymentSessionRepository.findSummaryByPayosOrderCode(code)
                .filter(s -> user.getId().equals(s.getUserId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch"));
        return verify(code, summary);
    }

    private Confirmation verify(long code, PaymentSessionRepository.Summary summary) {
        if (summary.getStatus() == PaymentSessionStatus.COMPLETED) {
            return completed(summary.getCompletedOrderId());
        }

        // Do not hold a database lock during the network request.
        return applyResult(code, summary, payOSService.getPayment(code));
    }

    private Confirmation applyResult(long code, PaymentSessionRepository.Summary summary,
                                     PayOSService.PaymentDetails details) {
        long expected = PayOSService.toAmount(summary.getTotal());
        if (expected <= 0 || details.orderCode() != code || details.amount() != expected) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Giao dịch PayOS không khớp");
        }
        boolean paid = "PAID".equals(details.status());
        boolean cancelled = "CANCELLED".equals(details.status()) || "EXPIRED".equals(details.status());
        if (!paid && !cancelled) {
            return new Confirmation(false, PaymentSessionStatus.PENDING, null);
        }
        if (details.amountPaid() != (paid ? expected : 0) || details.amountRemaining() != (paid ? 0 : expected)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cần đối soát số tiền PayOS");
        }

        return transactions.execute(tx -> {
            PaymentSession session = paymentSessionRepository.lockByPayosOrderCode(code)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch"));
            UUID ownerId = session.getUser() == null ? null : session.getUser().getId();
            if (!Objects.equals(summary.getUserId(), ownerId)
                    || expected != PayOSService.toAmount(session.getTotal())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Phiên thanh toán đã thay đổi");
            }
            if (session.getStatus() == PaymentSessionStatus.COMPLETED) {
                return completed(session.getCompletedOrderId());
            }
            if (cancelled) {
                if (session.getStatus() == PaymentSessionStatus.PENDING) {
                    inventory.settle(session, readSnapshots(session.getItemsJson()), false);
                    session.finish(PaymentSessionStatus.CANCELLED);
                }
                return new Confirmation(false, PaymentSessionStatus.CANCELLED, null);
            }
            if (session.getStatus() != PaymentSessionStatus.PENDING) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Giao dịch cần đối soát");
            }
            var items = readSnapshots(session.getItemsJson());
            if (items.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Thiếu sản phẩm trong giao dịch");
            }
            inventory.settle(session, items, true);
            Order order = createOrderFromSession(session, items);
            session.setCompletedOrderId(order.getId());
            session.finish(PaymentSessionStatus.COMPLETED);
            return completed(order.getId());
        });
    }

    private Confirmation completed(UUID orderId) {
        if (orderId == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Giao dịch thiếu đơn hàng");
        }
        return new Confirmation(true, PaymentSessionStatus.COMPLETED, orderId);
    }

    private Order createOrderFromSession(PaymentSession session, List<PaymentSessionItemSnapshot> snapshots) {
        // A verified late webhook may belong to a customer whose account was removed.
        User user = session.getUser();

        Order order = Order.builder()
                .id(UUID.randomUUID())
                .user(user)
                .payosOrderCode(session.getPayosOrderCode())
                .paymentStatus(PaymentStatus.PAID)
                .orderCode(buildOrderCode())
                .status(OrderStatus.PREPARING)
                .paymentMethod("PAYOS")
                .delivery(session.getDelivery())
                .shippingFee(session.getShippingFee())
                .couponId(session.getCouponId())
                .discountAmount(session.getDiscountAmount())
                .subtotal(session.getSubtotal())
                .total(session.getTotal())
                .build();

        saveOrder(order, snapshots);
        return order;
    }

    private List<OrderItem> orderItems(Order order, List<PaymentSessionItemSnapshot> snapshots) {
        List<OrderItem> orderItems = new ArrayList<>();
        for (PaymentSessionItemSnapshot snapshot : snapshots) {
            orderItems.add(OrderItem.builder()
                    .order(order)
                    .variantId(snapshot.getProductId())
                    .productName(snapshot.getProductName())
                    .variantName(snapshot.getVariantName())
                    .unitPrice(snapshot.getUnitPrice())
                    .quantity(snapshot.getQuantity())
                    .lineTotal(snapshot.getLineTotal())
                    .build());
        }

        return orderItems;
    }

    private void saveOrder(Order order, List<PaymentSessionItemSnapshot> snapshots) {
        order.setItems(orderItems(order, snapshots));
        OffsetDateTime now = OffsetDateTime.now();
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        orderRepository.save(order);
        history.save(new OrderStatusHistory(order, null, null, order.getPaymentMethod()));

        if (order.getUser() != null) {
            cartService.removePurchased(order.getUser().getId(), snapshots);
        }
    }

    private User getAuthenticatedUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated() || authentication.getName() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui long dang nhap");
        }
        return userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
    }

    private Coupon resolveCoupon(String couponCode, BigDecimal subtotal) {
        if (couponCode == null || couponCode.isBlank()) {
            return null;
        }

        Coupon coupon = couponRepository.lockByCode(couponCode.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Voucher khong ton tai"));

        if (coupon.getActive() == null || !coupon.getActive()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Voucher da bi khoa");
        }

        if (coupon.getQuantity() == null || coupon.getQuantity() <= coupon.getReservedQty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Voucher đã hết lượt khả dụng");
        }

        OffsetDateTime now = OffsetDateTime.now();
        if (coupon.getStartDate() != null && now.isBefore(coupon.getStartDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Voucher chua bat dau");
        }
        if (coupon.getEndDate() != null && now.isAfter(coupon.getEndDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Voucher da het han");
        }

        if (coupon.getMinOrderValue() != null && subtotal.compareTo(coupon.getMinOrderValue()) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Don hang chua du dieu kien ap dung voucher");
        }

        return coupon;
    }

    private BigDecimal calculateDiscountAmount(BigDecimal subtotal, Coupon coupon) {
        if (coupon == null || coupon.getDiscountValue() == null) {
            return BigDecimal.ZERO;
        }

        BigDecimal discountAmount;
        if ("percent".equalsIgnoreCase(coupon.getDiscountType())) {
            discountAmount = subtotal
                    .multiply(coupon.getDiscountValue())
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            if (coupon.getMaxDiscountValue() != null && discountAmount.compareTo(coupon.getMaxDiscountValue()) > 0) {
                discountAmount = coupon.getMaxDiscountValue();
            }
        } else {
            discountAmount = coupon.getDiscountValue();
        }

        if (discountAmount.compareTo(subtotal) > 0) {
            discountAmount = subtotal;
        }

        return discountAmount.setScale(2, RoundingMode.HALF_UP);
    }

    private long generatePayOSOrderCode(UUID value) {
        long combined = value.getMostSignificantBits() ^ value.getLeastSignificantBits();
        long normalized = Long.remainderUnsigned(combined, 9_000_000_000L);
        return 1_000_000_000L + normalized;
    }

    private String buildOrderCode() {
        String uuid = UUID.randomUUID().toString().replaceAll("-", "").toUpperCase();
        return "ORD-" + uuid.substring(0, 8);
    }

    private List<PaymentSessionItemSnapshot> readSnapshots(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<List<PaymentSessionItemSnapshot>>() {});
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khong doc duoc item snapshot", ex);
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khong the tao du lieu thanh toan", ex);
        }
    }

    private boolean isValidWebhook(PayOSWebhookRequest.WebhookData data, String signature) {
        try {
            Map<String, Object> payload = objectMapper.convertValue(data, new TypeReference<Map<String, Object>>() {});
            String computed = payload.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .map(entry -> entry.getKey() + "=" + encodeValue(entry.getValue()))
                    .reduce((left, right) -> left + "&" + right)
                    .map(value -> {
                        try {
                            return hmacSha256(value, payOSProperties.getChecksumKey());
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }
                    })
                    .orElse("");
            return computed.equalsIgnoreCase(signature);
        } catch (Exception ex) {
            return false;
        }
    }

    private String encodeValue(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Number number) {
            return number.toString();
        }
        if (value instanceof Boolean bool) {
            return bool.toString();
        }
        return String.valueOf(value);
    }

    private String hmacSha256(String payload, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] bytes = mac.doFinal(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(bytes);
    }

}
