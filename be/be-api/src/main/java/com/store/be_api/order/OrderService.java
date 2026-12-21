package com.store.be_api.order;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.store.be_api.coupon.CouponRepository;
import com.store.be_api.order.dto.AdminOrderListResponse;
import com.store.be_api.order.dto.AdminOrderResponse;
import com.store.be_api.order.dto.AdminUpdateOrderStatusRequest;
import com.store.be_api.order.dto.OrderItemResponse;
import com.store.be_api.order.dto.OrderListResponse;
import com.store.be_api.order.dto.OrderResponse;
import com.store.be_api.product.Product;
import com.store.be_api.product.ProductImage;
import com.store.be_api.product.ProductRepository;
import com.store.be_api.user.User;
import com.store.be_api.user.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository history;
    private final com.store.be_api.cancellation.CancellationRepository cancellations;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final CouponRepository couponRepository;

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    public OrderListResponse getOrders(Authentication authentication, int page, int size) {
        User user = getAuthenticatedUser(authentication);
        PageRequest pageRequest = PageRequest.of(page - 1, size);
        Page<Order> orderPage = orderRepository.findByUserOrderByCreatedAtDesc(user, pageRequest);
        long total = orderRepository.countByUser(user);

        List<OrderResponse> orders = orderPage.getContent().stream()
                .map(this::toResponse)
                .toList();

        return OrderListResponse.builder()
                .orders(orders)
                .total(total)
                .page(page)
                .size(size)
                .build();
    }

    public OrderResponse getOrderById(Authentication authentication, UUID orderId) {
        User user = getAuthenticatedUser(authentication);
        UUID lookupOrderId = Objects.requireNonNull(orderId, "orderId");
        Order order = orderRepository.findById(lookupOrderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));

        if (order.getUser() == null || !order.getUser().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }

        return toResponse(order);
    }

    public AdminOrderListResponse getAdminOrders(int page, int size, OrderStatus status) {
        PageRequest pageRequest = PageRequest.of(page - 1, size, Sort.by(Sort.Direction.DESC, "createdAt"));
    Page<Order> orderPage = status == null
        ? orderRepository.findAll(pageRequest)
            : orderRepository.findByStatus(status, pageRequest);

    long total = status == null
        ? orderRepository.count()
        : orderRepository.countByStatus(status);

    List<AdminOrderResponse> orders = orderPage.getContent().stream()
        .map(this::toAdminResponse)
        .toList();

        AdminOrderListResponse response = new AdminOrderListResponse();
        response.setOrders(orders);
        response.setTotal(total);
        response.setPage(page);
        response.setSize(size);
        return response;
    }

    @Transactional
    public AdminOrderResponse updateAdminOrderStatus(Authentication authentication, UUID orderId,
                                                      AdminUpdateOrderStatusRequest request) {
        if (request == null || request.getStatus() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu trạng thái đơn hàng");
        }
        User actor = getAuthenticatedUser(authentication);
        Order order = orderRepository.lockById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng"));
        OrderStatus previous = order.getStatus();
        OrderStatus next = request.getStatus();
        if (previous == next) return toAdminResponse(order);
        if (cancellations.existsByActiveOrderId(orderId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn đang chờ duyệt hủy. Vui lòng xử lý yêu cầu trước.");
        }
        if (!order.allowedAdminStatuses().contains(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Không thể chuyển từ " + previous.getLabel() + " sang " + next.getLabel()
                    + ". Vui lòng kiểm tra thanh toán và tải lại đơn hàng.");
        }
        if (order.awaitingCod() && next == OrderStatus.DELIVERED) {
            if (!request.isCodCollected()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Cần xác nhận đã thu đủ tiền COD");
            }
            order.setPaymentStatus(PaymentStatus.PAID);
        }
        order.setStatus(next);
        history.save(new OrderStatusHistory(order, previous, actor.getId(), "ADMIN"));
        return toAdminResponse(order);
    }

    private OrderResponse toResponse(Order order) {
        List<OrderItemResponse> itemResponses = new ArrayList<>();
        if (order.getItems() != null) {
            for (OrderItem item : order.getItems()) {
                String productImage = null;
                if (item.getVariantId() != null) {
                    Product product = productRepository.findById(item.getVariantId()).orElse(null);
                    if (product != null) {
                        List<ProductImage> images = product.getImages();
                        if (images != null && !images.isEmpty()) {
                            ProductImage primary = images.stream()
                                    .filter(img -> Boolean.TRUE.equals(img.getIsPrimary()))
                                    .findFirst()
                                    .orElse(images.get(0));
                            productImage = primary.getImageUrl();
                        }
                    }
                }
                itemResponses.add(OrderItemResponse.builder()
                        .id(item.getId().toString())
                        .productName(item.getProductName())
                        .variantName(item.getVariantName())
                        .unitPrice(item.getUnitPrice().doubleValue())
                        .quantity(item.getQuantity())
                        .lineTotal(item.getLineTotal().doubleValue())
                        .image(productImage)
                        .build());
            }
        }

        String createdAt = order.getCreatedAt() != null
                ? order.getCreatedAt().format(DATE_FORMATTER)
                : null;

        return OrderResponse.builder()
                .id(order.getId().toString())
                .orderCode(order.getDisplayOrderCode())
                .couponCode(resolveCouponCode(order.getCouponId()))
                .status(order.getStatus())
                .delivery(order.getDelivery())
                .paymentStatus(order.getPaymentStatus())
                .subtotal(order.getSubtotal().doubleValue())
                .discountAmount(order.getDiscountAmount().doubleValue())
                .shippingFee(order.getShippingFee().doubleValue())
                .total(order.getTotal().doubleValue())
                .paymentMethod(order.getPaymentMethod())
                .createdAt(createdAt)
                .items(itemResponses)
                .build();
    }

    private AdminOrderResponse toAdminResponse(Order order) {
        String createdAt = order.getCreatedAt() != null
                ? order.getCreatedAt().format(DATE_FORMATTER)
                : null;

        AdminOrderResponse response = new AdminOrderResponse();
        response.setId(order.getId().toString());
        response.setOrderCode(order.getDisplayOrderCode());
        response.setCustomerName(order.getUser() != null ? order.getUser().getFullName() : null);
        response.setCustomerEmail(order.getUser() != null ? order.getUser().getEmail() : null);
        response.setStatus(order.getStatus());
        response.setDelivery(order.getDelivery());
        response.setPaymentStatus(order.getPaymentStatus());
        boolean pending = order.getStatus() == OrderStatus.PREPARING && cancellations.existsByActiveOrderId(order.getId());
        response.setCancellationPending(pending);
        response.setAllowedStatuses(pending ? List.of() : order.allowedAdminStatuses());
        response.setSubtotal(order.getSubtotal().doubleValue());
        response.setDiscountAmount(order.getDiscountAmount().doubleValue());
        response.setShippingFee(order.getShippingFee().doubleValue());
        response.setTotal(order.getTotal().doubleValue());
        response.setPaymentMethod(order.getPaymentMethod());
        response.setCreatedAt(createdAt);
        return response;
    }

    private String resolveCouponCode(UUID couponId) {
        if (couponId == null) {
            return null;
        }

        return couponRepository.findById(couponId)
            .map(coupon -> coupon.getCode())
                .orElse(null);
    }

    private User getAuthenticatedUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Vui long dang nhap");
        }
        return userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
    }
}
