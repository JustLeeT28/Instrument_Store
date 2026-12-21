package com.store.be_api.payment;

import com.store.be_api.cart.Cart;
import com.store.be_api.cart.CartItem;
import com.store.be_api.cart.CartRepository;
import com.store.be_api.coupon.Coupon;
import com.store.be_api.coupon.CouponRepository;
import com.store.be_api.order.OrderRepository;
import com.store.be_api.order.OrderService;
import com.store.be_api.order.OrderStatus;
import com.store.be_api.order.PaymentStatus;
import com.store.be_api.order.ShippingDetails;
import com.store.be_api.order.dto.AdminUpdateOrderStatusRequest;
import com.store.be_api.order.dto.CheckoutRequest;
import com.store.be_api.order.dto.CheckoutResponse;
import com.store.be_api.product.Product;
import com.store.be_api.product.ProductRepository;
import com.store.be_api.user.User;
import com.store.be_api.user.UserRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
class ReservationTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        Integer port = Integer.getInteger("store.test.postgresPort");
        if (port == null) {
            registry.add("spring.datasource.url", () -> "jdbc:h2:mem:reservations;MODE=PostgreSQL");
        } else {
            String schema = "reservation_" + UUID.randomUUID().toString().replace("-", "");
            registry.add("spring.datasource.url", () -> "jdbc:postgresql://127.0.0.1:" + port + "/postgres?currentSchema=" + schema);
            registry.add("spring.flyway.schemas", () -> schema);
            registry.add("spring.datasource.username", () -> "storetest");
            registry.add("spring.flyway.placeholders.snapshotType", () -> "oid");
        }
    }

    @Autowired PayOSCheckoutService checkout;
    @Autowired ReservationExpiryJob job;
    @Autowired CartRepository carts;
    @Autowired ProductRepository products;
    @Autowired CouponRepository coupons;
    @Autowired UserRepository users;
    @Autowired OrderRepository orders;
    @Autowired com.store.be_api.cart.CartService cartService;
    @MockitoBean PayOSService gateway;
    private Product guitar;
    private Coupon coupon;
    private Authentication buyer;

    @BeforeEach
    void prepare() {
        // Other fixtures can also become due when the test advances time.
        when(gateway.getPayment(anyLong())).thenAnswer(call ->
                new PayOSService.PaymentDetails(call.getArgument(0), 10000, 0, 10000, "EXPIRED"));
        guitar = products.save(Product.builder().name("Guitar").slug(UUID.randomUUID().toString())
                .basePrice(BigDecimal.valueOf(11000)).stockQty(1).build());
        coupon = coupons.save(Coupon.builder().code(UUID.randomUUID().toString()).discountType("fixed")
                .discountValue(BigDecimal.valueOf(1000)).quantity(1).build());
        buyer = newBuyer(guitar);
        when(gateway.createPaymentLink(any(), any(), anyList(), anyLong())).thenAnswer(call ->
                new PayOSService.PaymentLinkResult("https://test.invalid/link",
                        ((com.store.be_api.order.Order) call.getArgument(0)).getPayosOrderCode()));
    }

    private Authentication newBuyer(Product item) {
        var user = users.save(User.builder().email(UUID.randomUUID() + "@test.local").passwordHash("test").build());
        var cart = Cart.builder().user(user).build();
        cart.getItems().add(CartItem.builder().cart(cart).product(item).quantity(1).build());
        carts.save(cart);
        return UsernamePasswordAuthenticationToken.authenticated(user.getEmail(), null, List.of());
    }

    @Autowired OrderService orderService;

    private CheckoutRequest request(String method) {
        return CheckoutRequest.builder().couponCode(coupon.getCode()).expectedTotal(BigDecimal.valueOf(10000))
                .paymentMethod(method).delivery(new ShippingDetails("An", "0912345678", "12 A", "B", "C", "Gọi trước")).build();
    }

    @Autowired jakarta.validation.Validator validator;
    @Autowired com.fasterxml.jackson.databind.ObjectMapper json;

    @Test
    void deliveryIsRequiredAndValidatedOnCheckout() throws Exception {
        var valid = request("COD");
        var decoded = json.readValue(json.writeValueAsBytes(valid), CheckoutRequest.class);
        assertThat(decoded.getDelivery()).isEqualTo(valid.getDelivery());
        assertThat(validator.validate(decoded)).isEmpty();
        decoded.setDelivery(null);
        assertThat(validator.validate(decoded)).isNotEmpty();
        decoded.setDelivery(new ShippingDetails(" ", "123", "", "", "", "x".repeat(301)));
        assertThat(validator.validate(decoded)).hasSize(6);
    }

    @Test
    void concurrentCodSubmissionsCannotBuyTheSameCartTwice() throws Exception {
        guitar.setStockQty(3);
        products.save(guitar);
        var start = new CyclicBarrier(2);
        java.util.concurrent.Callable<Boolean> submit = () -> {
            start.await(10, TimeUnit.SECONDS);
            var cod = request("COD");
            cod.setCouponCode(null);
            cod.setExpectedTotal(BigDecimal.valueOf(11000));
            try {
                return checkout.createCheckout(buyer, List.of(guitar.getId()), cod).getOrderId() != null;
            } catch (ResponseStatusException e) {
                assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                return false;
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(submit);
            var second = pool.submit(submit);
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        check(2,0,1,0);
    }

    @Test
    void cashOnDeliveryConsumesOnceAndRequiresCollection() {
        var ids = List.of(guitar.getId());
        assertThat(checkout.preview(buyer, ids, coupon.getCode()).total()).isEqualByComparingTo("10000");
        check(1,0,1,0);
        var id = checkout.createCheckout(buyer, ids, request("COD")).getOrderId();
        var order = orders.findById(id).orElseThrow();
        assertThat(order.getDelivery()).isEqualTo(request("COD").getDelivery());
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(order.getPayosOrderCode()).isNull();
        assertThatThrownBy(() -> checkout.createCheckout(buyer, ids, request("COD")))
                .isInstanceOf(ResponseStatusException.class);
        check(0,0,0,0);
        verifyNoInteractions(gateway);
        var change = new AdminUpdateOrderStatusRequest();
        change.setStatus(OrderStatus.SHIPPING);
        change.setShippingCarrier("Giao nhanh");
        change.setTrackingNumber("GH-123");
        assertThat(orderService.updateAdminOrderStatus(buyer, id, change).getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(orderService.getOrderById(buyer, id).getTrackingNumber()).isEqualTo("GH-123");
        change.setShippingCarrier(null);
        change.setTrackingNumber(null);
        change.setStatus(OrderStatus.DELIVERED);
        assertThatThrownBy(() -> orderService.updateAdminOrderStatus(buyer, id, change))
                .isInstanceOf(ResponseStatusException.class);
        change.setCodCollected(true);
        assertThat(orderService.updateAdminOrderStatus(buyer, id, change).getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void rejectsChangedTotalAndUnsupportedMethodWithoutAllocating() {
        var request = request("COD");
        request.setExpectedTotal(BigDecimal.ONE);
        assertThatThrownBy(() -> checkout.createCheckout(buyer, List.of(guitar.getId()), request))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> checkout.createCheckout(buyer, List.of(guitar.getId()), request("OTHER")))
                .isInstanceOf(ResponseStatusException.class);
        check(1,0,1,0);
    }

    @Test
    void activeLinkCannotSwitchAddressOrBecomeCod() {
        reserve(buyer);
        var changed = request("PAYOS");
        changed.setDelivery(new ShippingDetails("An", "0912345678", "34 D", "B", "C", null));
        assertThatThrownBy(() -> checkout.createCheckout(buyer, List.of(guitar.getId()), changed))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> checkout.createCheckout(buyer, List.of(guitar.getId()), request("COD")))
                .isInstanceOf(ResponseStatusException.class);
        check(1,1,1,1);
    }

    private CheckoutResponse reserve(Authentication auth) {
        return checkout.createCheckout(auth, List.of(guitar.getId()), request("PAYOS"));
    }

    private void check(int stock, int held, int uses, int reservedUses) {
        var p = products.findById(guitar.getId()).orElseThrow();
        var c = coupons.findById(coupon.getId()).orElseThrow();
        assertThat(p.getStockQty()).isEqualTo(stock);
        assertThat(p.getReservedQty()).isEqualTo(held);
        assertThat(c.getQuantity()).isEqualTo(uses);
        assertThat(c.getReservedQty()).isEqualTo(reservedUses);
    }

    @Test
    void sameCheckoutReusesLinkAndPaymentConsumesExactlyOnce() {
        var first = reserve(buyer);
        long code = first.getPayosOrderCode();
        assertThat(first.getExpiresAt()).isBetween(OffsetDateTime.now().plusMinutes(14), OffsetDateTime.now().plusMinutes(15));
        assertThat(reserve(buyer).getPayosOrderCode()).isEqualTo(code);
        verify(gateway).createPaymentLink(any(), any(), anyList(), eq(first.getExpiresAt().toEpochSecond()));
        check(1, 1, 1, 1);
        when(gateway.getPayment(code)).thenReturn(new PayOSService.PaymentDetails(code,10000,10000,0,"PAID"));
        var result = checkout.confirmSuccessfulPayment(buyer, code);
        assertThat(checkout.confirmSuccessfulPayment(buyer, code)).isEqualTo(result);
        assertThat(result.success()).isTrue();
        assertThat(orders.findById(result.orderId()).orElseThrow().getDelivery()).isEqualTo(request("PAYOS").getDelivery());
        check(0,0,0,0);
    }

    @Test
    void onlyTheOwnerCanCancelAndTheGatewayMustConfirm() {
        long code = reserve(buyer).getPayosOrderCode();
        var other = newBuyer(guitar);
        assertThat(checkout.pendingLinks(other)).isEmpty();
        assertThat(checkout.pendingLinks(buyer)).extracting(PaymentSessionRepository.PendingLink::getPayosOrderCode)
                .containsExactly(code);
        assertThatThrownBy(() -> checkout.cancelLink(other, code)).isInstanceOf(ResponseStatusException.class);
        verify(gateway, never()).getPayment(code);
        when(gateway.getPayment(code)).thenReturn(new PayOSService.PaymentDetails(code,10000,0,10000,"PENDING"));
        when(gateway.cancelByCustomer(code)).thenReturn(new PayOSService.PaymentDetails(code,10000,0,10000,"CANCELLED"));
        assertThat(checkout.cancelLink(buyer,code).status()).isEqualTo(PaymentSessionStatus.CANCELLED);
        assertThat(checkout.pendingLinks(buyer)).isEmpty();
        checkout.cancelLink(buyer,code);
        verify(gateway).cancelByCustomer(code);
        check(1,0,1,0);
    }

    @Test
    void paidAtCancellationCreatesOrderInsteadOfReleasingIt() {
        long code = reserve(buyer).getPayosOrderCode();
        when(gateway.getPayment(code)).thenReturn(new PayOSService.PaymentDetails(code,10000,10000,0,"PAID"));
        assertThat(checkout.cancelLink(buyer, code).success()).isTrue();
        verify(gateway, never()).cancelByCustomer(code);
        check(0,0,0,0);
    }

    @Test
    void lastItemCannotBeReservedByTwoBuyers() throws Exception {
        compete();
        check(1,1,1,1);
    }

    @Test
    void lastCouponFailureRollsBackProductHold() throws Exception {
        guitar.setStockQty(2);
        guitar = products.save(guitar);
        compete();
        check(2,1,1,1);
    }

    private void compete() throws Exception {
        var other = newBuyer(guitar);
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> competeForHold(buyer, start));
            var b = pool.submit(() -> competeForHold(other, start));
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        verify(gateway).createPaymentLink(any(), any(), anyList(), anyLong());
    }

    private boolean competeForHold(Authentication auth, CyclicBarrier barrier) throws Exception {
        barrier.await(5, TimeUnit.SECONDS);
        try {
            reserve(auth);
            return true;
        } catch (ResponseStatusException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            return false;
        }
    }

    @Test
    void expiredUnpaidLinkIsCancelledBeforeReleaseAndRechecksAreSafe() {
        var hold = reserve(buyer);
        long code = hold.getPayosOrderCode();
        when(gateway.getPayment(code)).thenReturn(new PayOSService.PaymentDetails(code,10000,0,10000,"PENDING"));
        when(gateway.cancelExpiredLink(code)).thenReturn(new PayOSService.PaymentDetails(code,10000,0,10000,"CANCELLED"));
        checkout.reconcileExpired(code, hold.getExpiresAt().minusSeconds(1));
        verify(gateway, never()).getPayment(code);
        job.checkDue(hold.getExpiresAt().plusSeconds(1));
        checkout.reconcileExpired(code, hold.getExpiresAt().plusMinutes(3));
        verify(gateway).cancelExpiredLink(code);
        check(1,0,1,0);
        assertThat(orders.findByPayosOrderCode(code)).isEmpty();
        assertThat(reserve(buyer).getPayosOrderCode()).isNotEqualTo(code);
    }

    @Test
    void providerTimeoutRetainsReservationAndLatePaymentWins() {
        var hold = reserve(buyer);
        long code = hold.getPayosOrderCode();
        when(gateway.getPayment(code)).thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY))
                .thenReturn(new PayOSService.PaymentDetails(code,10000,10000,0,"PAID"));
        job.checkDue(hold.getExpiresAt().plusSeconds(1));
        check(1,1,1,1);
        job.checkDue(hold.getExpiresAt().plusMinutes(3));
        check(0,0,0,0);
        assertThat(orders.findByPayosOrderCode(code)).isPresent();
        verify(gateway, never()).cancelExpiredLink(code);
    }

    @Test
    void checkoutPreservesAdditionalUnitsAddedDuringPayment() {
        long code = reserve(buyer).getPayosOrderCode();
        cartService.updateItem(buyer, guitar.getId(), 2);
        when(gateway.getPayment(code)).thenReturn(new PayOSService.PaymentDetails(code,10000,10000,0,"PAID"));
        checkout.confirmSuccessfulPayment(buyer, code);
        assertThat(cartService.getCart(buyer).getItems()).singleElement()
                .satisfies(item -> assertThat(item.getQuantity()).isOne());
    }

    @Test
    void partialAmountIsNeverReleasedOrCancelledAutomatically() {
        var hold = reserve(buyer);
        long code = hold.getPayosOrderCode();
        when(gateway.getPayment(code)).thenReturn(new PayOSService.PaymentDetails(code,10000,5000,5000,"PENDING"));
        job.checkDue(hold.getExpiresAt().plusSeconds(1));
        verify(gateway, never()).cancelExpiredLink(code);
        check(1,1,1,1);
    }

    @Test
    void paymentWhileCancellingIsSettledOnce() {
        var hold = reserve(buyer);
        long code = hold.getPayosOrderCode();
        when(gateway.getPayment(code)).thenReturn(new PayOSService.PaymentDetails(code,10000,0,10000,"PENDING"));
        when(gateway.cancelExpiredLink(code)).thenReturn(new PayOSService.PaymentDetails(code,10000,10000,0,"PAID"));
        job.checkDue(hold.getExpiresAt().plusSeconds(1));
        assertThat(checkout.confirmSuccessfulPayment(buyer, code).success()).isTrue();
        check(0,0,0,0);
    }

    @Test
    void rejectedLinkReleasesBothHolds() {
        doThrow(new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY))
                .when(gateway).createPaymentLink(any(), any(), anyList(), anyLong());
        assertThatThrownBy(() -> reserve(buyer)).isInstanceOf(ResponseStatusException.class);
        check(1,0,1,0);
    }
}
