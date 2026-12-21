package com.store.be_api.cancellation;

import com.store.be_api.coupon.*;
import com.store.be_api.order.*;
import com.store.be_api.order.dto.AdminUpdateOrderStatusRequest;
import com.store.be_api.product.*;
import com.store.be_api.user.*;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {"store.mail.enabled=false","app.frontend-base-url=https://example.invalid"})
class CancellationTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        Integer port = Integer.getInteger("store.test.postgresPort");
        if (port == null) registry.add("spring.datasource.url", () -> "jdbc:h2:mem:cancellation;MODE=PostgreSQL");
        else {
            String schema = "cancel_" + UUID.randomUUID().toString().replace("-", "");
            registry.add("spring.datasource.url", () -> "jdbc:postgresql://127.0.0.1:" + port + "/postgres?currentSchema=" + schema);
            registry.add("spring.flyway.schemas", () -> schema);
            registry.add("spring.datasource.username", () -> "storetest");
            registry.add("spring.flyway.placeholders.snapshotType", () -> "oid");
        }
    }
    @Autowired CancellationService service;
    @Autowired CancellationMail mail;
    @Autowired OrderService orderService;
    @Autowired OrderStatusHistoryRepository history;
    @Autowired OrderRepository orders;
    @Autowired UserRepository users;
    @Autowired CouponRepository coupons;
    @Autowired ProductRepository products;
    @Autowired JdbcTemplate db;
    private Authentication admin, buyer;
    private User customer;
    private Product guitar;
    private Coupon coupon;
    private Order order;
    private final CancellationService.Submission form = new CancellationService.Submission("Đặt nhầm", "Ghi chú riêng",
            new CancellationView.Bank("Test Bank","0012345678910","NGUYEN VAN A"));

    private Authentication token(User u) {
        return UsernamePasswordAuthenticationToken.authenticated(u.getEmail(), null, List.of());
    }

    @BeforeEach
    void prepare() {
        admin = token(users.save(User.builder().email(UUID.randomUUID()+"@example.invalid")
                .passwordHash("test").role(UserRole.ADMIN).build()));
        customer = users.save(User.builder().email(UUID.randomUUID()+"@example.invalid").passwordHash("test").build());
        buyer = token(customer);
        guitar = products.save(Product.builder().slug(UUID.randomUUID().toString()).name("Guitar")
                .basePrice(BigDecimal.valueOf(20000)).stockQty(3).reservedQty(1).build());
        coupon = coupons.save(Coupon.builder().code(UUID.randomUUID().toString()).discountType("fixed")
                .discountValue(BigDecimal.valueOf(1000)).quantity(1).build());
        order = makeOrder(PaymentStatus.PAID, "PAYOS");
    }

    private Order makeOrder(PaymentStatus payment, String method) {
        Order o = Order.builder().orderCode("ORD-" + UUID.randomUUID().toString().substring(0,8))
                .paymentMethod(method).paymentStatus(payment).user(customer).couponId(coupon.getId())
                .subtotal(BigDecimal.valueOf(40000)).discountAmount(BigDecimal.valueOf(1000))
                .total(BigDecimal.valueOf(39000)).build();
        o.getItems().add(OrderItem.builder().productName("Guitar").variantId(guitar.getId()).quantity(2)
                .unitPrice(guitar.getBasePrice()).lineTotal(o.getSubtotal()).order(o).build());
        return orders.saveAndFlush(o);
    }

    private UUID submit() { return service.submit(buyer, order.getId(), form).id(); }

    private void ship() {
        var req = new AdminUpdateOrderStatusRequest();
        req.setStatus(OrderStatus.SHIPPING);
        req.setSelfDelivery(true);
        orderService.updateAdminOrderStatus(admin, order.getId(), req);
    }

    @Test void onlyOwnerCanSubmitAndOnlyAdminCanReadBankData() {
        assertThatThrownBy(() -> service.submit(admin,order.getId(),form)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.submit(buyer,order.getId(),new CancellationService.Submission("x","",null)))
                .isInstanceOf(ResponseStatusException.class);
        UUID id = submit();
        assertThatThrownBy(this::submit).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.detail(buyer,id)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.review(buyer,id,true,null)).isInstanceOf(ResponseStatusException.class);
        assertThat(service.detail(admin,id).bank()).isEqualTo(form.bank());
        assertThat(service.mine(buyer,order.getId()).getFirst().bank()).isNull();
        assertThat(db.queryForObject("select bank_cipher from cancellation_requests where id=?",String.class,id))
                .doesNotContain(form.bank().accountNumber());
    }

    @Test void pendingPreventsShippingAndRejectionReopensIt() {
        var id = submit();
        assertThatThrownBy(this::ship).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.review(admin,id,false," ")).isInstanceOf(ResponseStatusException.class);
        service.review(admin,id,false,"Đã bàn giao cho đơn vị giao hàng");
        assertThat(service.detail(admin,id).bank()).isNull();
        ship();
        assertThatThrownBy(this::submit).isInstanceOf(ResponseStatusException.class);
        assertThat(products.findById(guitar.getId()).orElseThrow().getStockQty()).isEqualTo(3);
    }

    @Test void concurrentApprovalRestocksExactlyOnce() throws Exception {
        var id = submit();
        var start = new CyclicBarrier(2);
        Callable<Boolean> approve = () -> {
            start.await(5,TimeUnit.SECONDS);
            try { service.review(admin,id,true,null); return true; }
            catch (ResponseStatusException e) { assertThat(e.getStatusCode().value()).isEqualTo(409); return false; }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(approve);
            var second = pool.submit(approve);
            assertThat(List.of(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true,false);
        }
        var product = products.findById(guitar.getId()).orElseThrow();
        assertThat(product.getStockQty()).isEqualTo(5);
        assertThat(product.getReservedQty()).isOne();
        assertThat(coupons.findById(coupon.getId()).orElseThrow().getQuantity()).isEqualTo(2);
        assertThat(orders.findById(order.getId()).orElseThrow().getPaymentStatus()).isEqualTo(PaymentStatus.REFUND_PENDING);
    }

    @Test void manualTransferRequiresReferenceAndPrivateReceipt() throws Exception {
        var id = submit();
        assertThatThrownBy(() -> service.refund(admin,id,"TX123",null)).isInstanceOf(ResponseStatusException.class);
        service.review(admin,id,true,null);
        assertThatThrownBy(() -> service.refund(admin,id," ",null)).isInstanceOf(ResponseStatusException.class);
        var fake = new MockMultipartFile("receipt","x.png","image/png",new byte[]{1,2,3});
        assertThatThrownBy(() -> service.refund(admin,id,"TX123",fake)).isInstanceOf(ResponseStatusException.class);
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1,1,1),"png",out);
        var file = new MockMultipartFile("receipt","x.png","image/png",out.toByteArray());
        var result = service.refund(admin,id,"TX123",file);
        assertThat(result.status()).isEqualTo("REFUNDED");
        assertThat(result.refundedBy()).isNotNull();
        assertThat(service.detail(admin,id).bank()).isNull();
        assertThat(service.receipt(admin,id)).isNotEmpty();
        assertThatThrownBy(() -> service.receipt(buyer,id)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.refund(admin,id,"TX124",null)).isInstanceOf(ResponseStatusException.class);
        assertThat(history.findByOrderIdOrderByChangedAtAsc(order.getId())).hasSize(2);
        order = makeOrder(PaymentStatus.PAID,"PAYOS");
        var another = submit();
        service.review(admin,another,true,null);
        assertThatThrownBy(() -> service.refund(admin,another,"tx123",null)).isInstanceOf(ResponseStatusException.class);
    }

    @Test void unpaidCodDoesNotRequireBankDetailsOrRefund() {
        order = makeOrder(PaymentStatus.PENDING,"COD");
        var request = service.submit(buyer,order.getId(),new CancellationService.Submission("Đặt nhầm",null,null));
        assertThat(service.review(admin,request.id(),true,null).status()).isEqualTo("CANCELLED");
        assertThat(orders.findById(order.getId()).orElseThrow().getPaymentStatus()).isEqualTo(PaymentStatus.CANCELLED);
    }

    @Test void mailRetryPreservesRequestAndOmitsBankAndNotes() throws Exception {
        db.update("update cancellation_mail set sent_at=current_timestamp");
        UUID id = submit();
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenAnswer(call -> new MimeMessage(Session.getInstance(new Properties())));
        doThrow(new MailSendException("offline")).doNothing().when(sender).send(any(MimeMessage.class));
        mail.dispatch(sender,"admin@example.invalid","shop@example.invalid");
        assertThat(db.queryForObject("select attempts from cancellation_mail where request_id=? and sent_at is null",Integer.class,id)).isOne();
        assertThat(service.detail(admin,id).status()).isEqualTo("REQUESTED");
        db.update("update cancellation_mail set next_attempt=? where request_id=?",java.time.OffsetDateTime.now().minusMinutes(1),id);
        mail.dispatch(sender,"admin@example.invalid","shop@example.invalid");
        service.review(admin,id,false,"Từ chối thử nghiệm");
        mail.dispatch(sender,"admin@example.invalid","shop@example.invalid");
        var messages = org.mockito.ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender,times(3)).send(messages.capture());
        var sent = messages.getAllValues();
        assertThat(sent.get(1).getAllRecipients()[0].toString()).isEqualTo("admin@example.invalid");
        assertThat(sent.get(1).getContent().toString()).contains("/admin/cancellations?id=" + id)
                .doesNotContain(form.bank().accountNumber(),form.note(),form.bank().holder());
        assertThat(sent.get(2).getAllRecipients()[0].toString()).isEqualTo(customer.getEmail());
        assertThat(sent.get(2).getContent().toString()).contains("Từ chối thử nghiệm");
    }
}
