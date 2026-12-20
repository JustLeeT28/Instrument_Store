package com.store.be_api.cancellation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.store.be_api.cancellation.CancellationView.Bank;
import com.store.be_api.coupon.CouponRepository;
import com.store.be_api.order.*;
import com.store.be_api.product.ProductRepository;
import com.store.be_api.user.*;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.*;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static com.store.be_api.cancellation.Cancellation.Status.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CancellationService {
    private final CancellationRepository requests;
    private final OrderRepository orders;
    private final UserRepository users;
    private final ProductRepository products;
    private final CouponRepository coupons;
    private final OrderStatusHistoryRepository history;
    private final RefundVault vault;
    private final ObjectMapper mapper;
    private final JdbcTemplate db;

    public record Submission(String reason, String note, Bank bank) {}
    public record Queue(List<CancellationView> items, long total, long pending) {}

    private User user(Authentication auth, boolean admin) {
        if (auth == null || !auth.isAuthenticated()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        User user = users.findByEmail(auth.getName()).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!user.isStatus() || (admin && user.getRole() != UserRole.ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return user;
    }

    private Order owned(Authentication auth, UUID id, boolean lock) {
        var customer = user(auth, false);
        return (lock ? orders.lockById(id) : orders.findById(id))
                .filter(o -> o.getUser() != null && customer.getId().equals(o.getUser().getId()))
                .orElseThrow(this::missing);
    }

    public List<CancellationView> mine(Authentication auth, UUID orderId) {
        owned(auth, orderId, false);
        return requests.findByOrderIdOrderByRequestedAtDesc(orderId).stream()
                .map(c -> CancellationView.of(c, false, null)).toList();
    }

    @Transactional
    public CancellationView submit(Authentication auth, UUID orderId, Submission input) {
        Order order = owned(auth, orderId, true);
        if (order.getStatus() != OrderStatus.PREPARING || requests.existsByActiveOrderId(orderId)) {
            throw conflict("Đơn không thể hủy hoặc đã có yêu cầu đang chờ duyệt.");
        }
        boolean paid = order.getPaymentStatus() == PaymentStatus.PAID;
        if (!paid && !(order.getPaymentStatus() == PaymentStatus.PENDING && "COD".equals(order.getPaymentMethod()))) {
            throw conflict("Cửa hàng cần đối soát thanh toán trước khi hủy.");
        }
        var c = new Cancellation();
        c.setOrder(order);
        c.setActiveOrderId(orderId);
        c.setCustomerId(order.getUser().getId());
        c.setReason(required(input.reason(), 180, "lý do hủy"));
        c.setNote(input.note() == null || input.note().isBlank() ? null : required(input.note(), 1000, "ghi chú"));
        c.setAmount(order.getTotal());
        if (paid) {
            Bank bank = input.bank();
            if (bank == null || bank.accountNumber() == null || !bank.accountNumber().matches("[0-9]{4,30}")) {
                throw bad("Số tài khoản phải gồm 4 đến 30 chữ số.");
            }
            Bank validated = new Bank(required(bank.bankName(), 100, "ngân hàng"), bank.accountNumber(),
                    required(bank.holder(), 120, "chủ tài khoản"));
            try {
                c.setBankCipher(vault.encrypt(mapper.writeValueAsBytes(validated), "bank:" + c.getId()));
            } catch (IOException ex) {
                throw bad("Thông tin nhận tiền không hợp lệ.");
            }
        }
        c = requests.saveAndFlush(c);
        queueMail(c);
        return CancellationView.of(c, false, null);
    }

    public Queue list(Authentication auth, Cancellation.Status tab, int page) {
        user(auth, true);
        var states = tab == REFUNDED ? List.of(REFUNDED, CANCELLED) : List.of(tab);
        var rows = requests.findByStatusInOrderByRequestedAtDesc(states, PageRequest.of(Math.max(0, page - 1), 20));
        return new Queue(rows.stream().map(c -> CancellationView.of(c, true, null)).toList(),
                rows.getTotalElements(), requests.countByStatusIn(List.of(REQUESTED, REFUND_PENDING)));
    }

    public CancellationView detail(Authentication auth, UUID id) {
        user(auth, true);
        Cancellation c = requests.findById(id).orElseThrow(this::missing);
        Bank bank = null;
        if (c.getBankCipher() != null && (c.getStatus() == REQUESTED || c.getStatus() == REFUND_PENDING)) {
            try {
                bank = mapper.readValue(vault.decrypt(c.getBankCipher(), "bank:" + id), Bank.class);
            } catch (IOException ex) {
                throw conflict("Không đọc được thông tin hoàn tiền.");
            }
        }
        return CancellationView.of(c, true, bank);
    }

    // Acquire the order lock before loading the mutable request, including on retries.
    private Cancellation locked(UUID id) {
        UUID orderId = requests.orderIdFor(id).orElseThrow(this::missing);
        orders.lockById(orderId).orElseThrow(this::missing);
        return requests.findById(id).orElseThrow(this::missing);
    }

    @Transactional
    public CancellationView review(Authentication auth, UUID id, boolean approve, String reason) {
        User actor = user(auth, true);
        Cancellation c = locked(id);
        Order o = c.getOrder();
        if (c.getStatus() != REQUESTED || o.getStatus() != OrderStatus.PREPARING) {
            throw conflict("Yêu cầu đã được xử lý hoặc đơn hàng đã thay đổi.");
        }
        c.setReviewedAt(OffsetDateTime.now());
        c.setReviewedBy(actor.getId());
        if (!approve) {
            c.setRejectionReason(required(reason, 500, "lý do từ chối"));
            c.setStatus(REJECTED);
            c.setBankCipher(null);
        } else {
            boolean paid = o.getPaymentStatus() == PaymentStatus.PAID;
            if (o.getTotal().compareTo(c.getAmount()) != 0 || paid != (c.getBankCipher() != null)
                    || (!paid && !(o.getPaymentStatus() == PaymentStatus.PENDING && "COD".equals(o.getPaymentMethod())))) {
                throw conflict("Thông tin thanh toán đã thay đổi. Cần đối soát trước khi hủy.");
            }
            restore(o);
            o.setStatus(OrderStatus.CANCELLED);
            o.setPaymentStatus(paid ? PaymentStatus.REFUND_PENDING : PaymentStatus.CANCELLED);
            c.setStatus(paid ? REFUND_PENDING : CANCELLED);
        }
        // Native inventory locks may flush pending writes. Clear the key only with a final decision.
        c.setActiveOrderId(null);
        history.save(new OrderStatusHistory(o, OrderStatus.PREPARING, actor.getId(), approve ? "CANCEL_APPROVED" : "CANCEL_REJECTED"));
        queueMail(c);
        return CancellationView.of(c, true, null);
    }

    private void restore(Order o) {
        Map<UUID,Integer> quantities = new TreeMap<>();
        for (var item : o.getItems()) {
            if (item.getVariantId() == null) throw conflict("Thiếu mã sản phẩm để hoàn kho.");
            quantities.merge(item.getVariantId(), item.getQuantity(), Math::addExact);
        }
        quantities.forEach((id, qty) -> {
            var p = products.lockById(id).orElseThrow(() -> conflict("Không tìm thấy sản phẩm để hoàn kho."));
            p.setStockQty(Math.addExact(p.getStockQty(), qty));
        });
        if (o.getCouponId() != null) {
            var coupon = coupons.lockById(o.getCouponId()).orElseThrow(() -> conflict("Không tìm thấy voucher để hoàn lượt."));
            coupon.setQuantity(Math.addExact(coupon.getQuantity(), 1));
        }
    }

    @Transactional
    public CancellationView refund(Authentication auth, UUID id, String reference, MultipartFile receipt) {
        User actor = user(auth, true);
        String ref = required(reference, 100, "mã giao dịch").toUpperCase(Locale.ROOT);
        if (!ref.matches("[A-Z0-9._/-]{3,100}")) throw bad("Mã giao dịch không hợp lệ.");
        byte[] proof = readReceipt(receipt);
        Cancellation c = locked(id);
        Order o = c.getOrder();
        if (c.getStatus() != REFUND_PENDING || o.getPaymentStatus() != PaymentStatus.REFUND_PENDING
                || o.getStatus() != OrderStatus.CANCELLED || o.getTotal().compareTo(c.getAmount()) != 0) {
            throw conflict("Yêu cầu không còn ở trạng thái chờ hoàn tiền.");
        }
        if (requests.existsByRefundRef(ref)) throw conflict("Mã giao dịch đã được sử dụng.");
        if (proof != null) c.setReceiptCipher(vault.encrypt(proof, "receipt:" + id));
        c.setRefundRef(ref);
        c.setRefundedAt(OffsetDateTime.now());
        c.setRefundedBy(actor.getId());
        c.setStatus(REFUNDED);
        c.setBankCipher(null);
        o.setPaymentStatus(PaymentStatus.REFUNDED);
        try {
            requests.flush();
        } catch (DataIntegrityViolationException ex) {
            throw conflict("Không thể ghi nhận mã giao dịch trùng.");
        }
        history.save(new OrderStatusHistory(o, OrderStatus.CANCELLED, actor.getId(), "MANUAL_REFUND"));
        queueMail(c);
        return CancellationView.of(c, true, null);
    }

    private byte[] readReceipt(MultipartFile file) {
        if (file == null || file.isEmpty()) return null;
        if (file.getSize() > 2 * 1024 * 1024) throw bad("Biên lai tối đa 2 MB.");
        try (var stream = ImageIO.createImageInputStream(file.getInputStream())) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw bad("Biên lai phải là ảnh PNG hoặc JPEG.");
            var reader = readers.next();
            try {
                reader.setInput(stream);
                if (!Set.of("PNG","JPEG").contains(reader.getFormatName().toUpperCase(Locale.ROOT))
                        || (long) reader.getWidth(0) * reader.getHeight(0) > 12000000L) {
                    throw bad("Ảnh biên lai không hợp lệ hoặc quá lớn.");
                }
                var output = new java.io.ByteArrayOutputStream();
                ImageIO.write(reader.read(0), "png", output);
                if (output.size() > 4 * 1024 * 1024) throw bad("Vui lòng giảm kích thước ảnh.");
                return output.toByteArray();
            } finally { reader.dispose(); }
        } catch (IOException ex) {
            throw bad("Không đọc được ảnh biên lai.");
        }
    }

    public byte[] receipt(Authentication auth, UUID id) {
        user(auth, true);
        var c = requests.findById(id).orElseThrow(this::missing);
        if (c.getReceiptCipher() == null) throw missing();
        return vault.decrypt(c.getReceiptCipher(), "receipt:" + id);
    }

    private void queueMail(Cancellation c) {
        db.update("insert into cancellation_mail(id,request_id,event,next_attempt) values(?,?,?,?)",
                UUID.randomUUID(), c.getId(), c.getStatus().name(), OffsetDateTime.now());
    }

    private String required(String input, int limit, String label) {
        if (input == null || input.isBlank() || input.strip().length() > limit) throw bad("Vui lòng kiểm tra " + label + ".");
        return input.strip();
    }

    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
    private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
    private ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hoặc yêu cầu."); }
}
