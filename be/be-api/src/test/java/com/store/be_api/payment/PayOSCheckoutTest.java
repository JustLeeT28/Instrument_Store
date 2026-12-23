package com.store.be_api.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.store.be_api.coupon.Coupon;
import com.store.be_api.coupon.CouponRepository;
import com.store.be_api.order.OrderRepository;
import com.store.be_api.product.Product;
import com.store.be_api.product.ProductRepository;
import com.store.be_api.user.User;
import com.store.be_api.user.UserRepository;
import java.math.BigDecimal;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@AutoConfigureMockMvc
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:payments;MODE=PostgreSQL",
        "payos.checksum-key=test-checksum"})
class PayOSCheckoutTest {
    @Autowired MockMvc mvc;
    @Autowired PayOSCheckoutService checkout;
    @Autowired UserRepository users;
    @Autowired PaymentSessionRepository sessions;
    @Autowired OrderRepository orders;
    @Autowired ProductRepository products;
    @Autowired CouponRepository coupons;
    @Autowired ObjectMapper mapper;
    @MockitoBean PayOSService gateway;

    private long code;
    private Authentication auth;
    private Product product;
    private Coupon coupon;

    @BeforeEach
    void prepare() throws Exception {
        code = 1000000000L + sessions.count();
        var user = users.save(User.builder().email(code + "@test.local").passwordHash("test").build());
        auth = UsernamePasswordAuthenticationToken.authenticated(user.getEmail(), null, List.of());
        product = products.save(Product.builder().name("Guitar").slug("guitar-" + code)
                .basePrice(BigDecimal.valueOf(11000)).stockQty(3).build());
        coupon = coupons.save(Coupon.builder().code("OFF" + code).discountType("fixed")
                .discountValue(BigDecimal.valueOf(1000)).quantity(2).build());
        var item = PaymentSessionItemSnapshot.builder().productId(product.getId()).productName("Guitar")
                .quantity(1).unitPrice(product.getBasePrice()).lineTotal(product.getBasePrice()).build();
        sessions.save(PaymentSession.builder().user(user).payosOrderCode(code).paymentMethod("PAYOS")
                .subtotal(product.getBasePrice()).total(BigDecimal.valueOf(10000))
                .couponId(coupon.getId()).discountAmount(coupon.getDiscountValue())
                .itemsJson(mapper.writeValueAsString(List.of(item)))
                .productIdsJson(mapper.writeValueAsString(List.of(product.getId()))).build());
    }

    @Test
    void onlyWebhookAcceptsAnonymousRequestsAndStillChecksSignature() throws Exception {
        mvc.perform(post("/payments/payos/confirm/{code}", code)).andExpect(status().isUnauthorized())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("WWW-Authenticate", "Bearer"));
        mvc.perform(post("/payments/payos/webhook").contentType("application/json")
                .content("{\"data\":{},\"signature\":\"bad\"}")).andExpect(status().isBadRequest());
        verifyNoInteractions(gateway);
    }

    @Test
    void webhookAndBrowserCompleteOnlyOnce() throws Exception {
        var barrier = new CyclicBarrier(2);
        when(gateway.getPayment(code)).thenAnswer(call -> {
            barrier.await(10, TimeUnit.SECONDS);
            return new PayOSService.PaymentDetails(code, 10000, 10000, 0, "PAID");
        });
        var webhook = signedWebhook(10000);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var browser = pool.submit(() -> checkout.confirmSuccessfulPayment(auth, code));
            var notification = pool.submit(() -> checkout.handleWebhook(webhook));
            notification.get(15, TimeUnit.SECONDS);
            var result = browser.get(15, TimeUnit.SECONDS);
            assertThat(result.success()).isTrue();
            assertThat(orders.findByPayosOrderCode(code).orElseThrow().getId()).isEqualTo(result.orderId());
            assertThat(checkout.confirmSuccessfulPayment(auth, code)).isEqualTo(result);
            checkout.handleWebhook(webhook);
        }
        verify(gateway, times(2)).getPayment(code);
        assertThat(products.findById(product.getId()).orElseThrow().getStockQty()).isEqualTo(2);
        assertThat(coupons.findById(coupon.getId()).orElseThrow().getQuantity()).isEqualTo(1);
    }

    @Test
    void detachedPaymentCanOnlyBeCompletedByVerifiedWebhook() throws Exception {
        var session = sessions.findAll().stream().filter(s -> s.getPayosOrderCode() == code)
                .findFirst().orElseThrow();
        session.setUser(null);
        sessions.saveAndFlush(session);
        assertThatThrownBy(() -> checkout.confirmSuccessfulPayment(auth, code))
                .isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(gateway);
        when(gateway.getPayment(code)).thenReturn(
                new PayOSService.PaymentDetails(code, 10000, 10000, 0, "PAID"));
        checkout.handleWebhook(signedWebhook(10000));
        checkout.handleWebhook(signedWebhook(10000));
        assertThat(orders.findByPayosOrderCode(code).orElseThrow().getUser()).isNull();
        verify(gateway, times(1)).getPayment(code);
        assertThat(products.findById(product.getId()).orElseThrow().getStockQty()).isEqualTo(2);
    }

    @Test
    void pendingOrCancelledNeverCreatesAnOrder() {
        when(gateway.getPayment(code)).thenReturn(
                new PayOSService.PaymentDetails(code, 10000, 0, 10000, "PENDING"),
                new PayOSService.PaymentDetails(code, 10000, 0, 10000, "CANCELLED"));
        assertThat(checkout.confirmSuccessfulPayment(auth, code).status()).isEqualTo(PaymentSessionStatus.PENDING);
        assertThat(checkout.confirmSuccessfulPayment(auth, code).status()).isEqualTo(PaymentSessionStatus.CANCELLED);
        assertThat(sessions.findSummaryByPayosOrderCode(code).orElseThrow().getStatus())
                .isEqualTo(PaymentSessionStatus.CANCELLED);
        assertThat(orders.findByPayosOrderCode(code)).isEmpty();
    }

    @Test
    void mismatchedPaymentNeverChangesStock() {
        for (var response : List.of(new PayOSService.PaymentDetails(code + 1, 10000, 10000, 0, "PAID"),
                new PayOSService.PaymentDetails(code, 9000, 9000, 0, "PAID"),
                new PayOSService.PaymentDetails(code, 10000, 9000, 1000, "PAID"))) {
            when(gateway.getPayment(code)).thenReturn(response);
            assertThatThrownBy(() -> checkout.confirmSuccessfulPayment(auth, code))
                    .isInstanceOf(ResponseStatusException.class);
        }
        assertThat(orders.findByPayosOrderCode(code)).isEmpty();
        assertThat(products.findById(product.getId()).orElseThrow().getStockQty()).isEqualTo(3);
    }

    @Test
    void rejectsMissingOrWrongOwnerBeforeCallingPayOS() {
        var other = users.save(User.builder().email(UUID.randomUUID() + "@test.local").passwordHash("test").build());
        var token = UsernamePasswordAuthenticationToken.authenticated(other.getEmail(), null, List.of());
        assertThatThrownBy(() -> checkout.confirmSuccessfulPayment(null, code)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> checkout.confirmSuccessfulPayment(token, code)).isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(gateway);
    }

    @Test
    void rejectsInvalidSignatureAndWrongWebhookAmount() throws Exception {
        var request = signedWebhook(10000);
        request.setSignature("invalid");
        assertThatThrownBy(() -> checkout.handleWebhook(request)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> checkout.handleWebhook(signedWebhook(9999))).isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(gateway);
    }

    private PayOSWebhookRequest signedWebhook(long amount) throws Exception {
        var data = new PayOSWebhookRequest.WebhookData();
        data.setOrderCode(code);
        data.setAmount(amount);
        data.setCode("00");
        data.setCurrency("VND");
        String payload = "accountNumber=&amount=" + amount + "&code=00&counterAccountBankId=&counterAccountBankName="
                + "&counterAccountName=&counterAccountNumber=&currency=VND&desc=&description=&orderCode=" + code
                + "&paymentLinkId=&reference=&transactionDateTime=&virtualAccountName=&virtualAccountNumber=";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("test-checksum".getBytes(UTF_8), "HmacSHA256"));
        return new PayOSWebhookRequest("00", "", true, data, HexFormat.of().formatHex(mac.doFinal(payload.getBytes(UTF_8))));
    }
}
