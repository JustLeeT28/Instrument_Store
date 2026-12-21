package com.store.be_api.order;

import com.store.be_api.order.dto.AdminUpdateOrderStatusRequest;
import com.store.be_api.revenue.RevenueService;
import com.store.be_api.user.User;
import com.store.be_api.user.UserRepository;
import com.store.be_api.user.UserRole;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Transactional
class OrderLifecycleTest {
    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry registry) {
        Integer port = Integer.getInteger("store.test.postgresPort");
        if (port == null) {
            registry.add("spring.datasource.url", () -> "jdbc:h2:mem:lifecycle;MODE=PostgreSQL");
        } else {
            String schema = "lifecycle_" + UUID.randomUUID().toString().replace("-", "");
            registry.add("spring.datasource.url", () -> "jdbc:postgresql://127.0.0.1:" + port + "/postgres?currentSchema=" + schema);
            registry.add("spring.flyway.schemas", () -> schema);
            registry.add("spring.datasource.username", () -> "storetest");
            registry.add("spring.flyway.placeholders.snapshotType", () -> "oid");
        }
    }

    @Autowired OrderRepository orders;
    @Autowired UserRepository users;
    @Autowired OrderService service;
    @Autowired OrderStatusHistoryRepository history;
    @Autowired RevenueService revenue;
    private User admin;
    private Order order;

    @BeforeEach
    void setup() {
        admin = users.save(User.builder().email(UUID.randomUUID() + "@test.local")
                .passwordHash("test").role(UserRole.ADMIN).build());
        order = create(OrderStatus.PREPARING, PaymentStatus.PAID);
    }

    private Order create(OrderStatus status, PaymentStatus payment) {
        return orders.saveAndFlush(Order.builder().user(admin).subtotal(BigDecimal.TEN)
                .total(BigDecimal.TEN).status(status).paymentStatus(payment).build());
    }

    private void change(OrderStatus next) {
        var request = new AdminUpdateOrderStatusRequest();
        request.setStatus(next);
        request.setSelfDelivery(next == OrderStatus.SHIPPING);
        var token = new UsernamePasswordAuthenticationToken(admin.getEmail(), null);
        service.updateAdminOrderStatus(token, order.getId(), request);
    }

    @Test
    void deliveryIsOneWayAndRetryDoesNotDuplicateHistory() {
        change(OrderStatus.SHIPPING);
        change(OrderStatus.SHIPPING);
        change(OrderStatus.DELIVERED);
        assertThat(history.findByOrderIdOrderByChangedAtAsc(order.getId()))
                .allMatch(entry -> admin.getId().equals(entry.getActorId()))
                .extracting(OrderStatusHistory::getNewStatus)
                .containsExactly(OrderStatus.SHIPPING, OrderStatus.DELIVERED);
        assertThatThrownBy(() -> change(OrderStatus.PREPARING)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void trackingIsSearchableAndOnlyOwnerSeesHistory() {
        var token = new UsernamePasswordAuthenticationToken(admin.getEmail(), null);
        var request = new AdminUpdateOrderStatusRequest();
        request.setStatus(OrderStatus.SHIPPING);
        request.setShippingCarrier("  Giao nhanh ");
        request.setTrackingNumber(" VN-1024 ");
        var result = service.updateAdminOrderStatus(token, order.getId(), request);
        assertThat(result.getTrackingNumber()).isEqualTo("VN-1024");
        service.updateAdminOrderStatus(token, order.getId(), request);
        var detail = service.getOrderById(token, order.getId());
        assertThat(detail.getShippingCarrier()).isEqualTo("Giao nhanh");
        assertThat(detail.getHistory()).hasSize(1);
        assertThat(detail.getHistory().getFirst().status()).isEqualTo(OrderStatus.SHIPPING);
        assertThat(detail.getHistory().getFirst().changedAt()).isNotNull();
        var found = service.getAdminOrders(1, 10, OrderStatus.SHIPPING, " vn-1024 ");
        assertThat(found.getTotal()).isEqualTo(1);
        assertThat(found.getCounts().get(OrderStatus.SHIPPING)).isPositive();
        assertThat(service.getAdminOrders(1, 10, null, order.getDisplayOrderCode()).getTotal()).isEqualTo(1);
        assertThat(service.getAdminOrders(1, 10, OrderStatus.DELIVERED, "VN-1024").getTotal()).isZero();
        var other = users.save(User.builder().email(UUID.randomUUID() + "@test.local").passwordHash("test").build());
        var stranger = new UsernamePasswordAuthenticationToken(other.getEmail(), null);
        assertThatThrownBy(() -> service.getOrderById(stranger, order.getId()))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
    }

    @Test
    void invalidShipmentDoesNotAdvanceOrder() {
        var token = new UsernamePasswordAuthenticationToken(admin.getEmail(), null);
        var request = new AdminUpdateOrderStatusRequest();
        request.setStatus(OrderStatus.SHIPPING);
        request.setShippingCarrier("Vận chuyển");
        for (var invalid : java.util.List.of("", "   ", "XX 01", "x".repeat(101))) {
            request.setTrackingNumber(invalid);
            assertThatThrownBy(() -> service.updateAdminOrderStatus(token, order.getId(), request))
                    .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
        }
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PREPARING);
        assertThat(history.findByOrderIdOrderByChangedAtAsc(order.getId())).isEmpty();
    }

    @Test
    void conflictingDispatchCannotReplaceSelfDelivery() {
        change(OrderStatus.SHIPPING);
        var request = new AdminUpdateOrderStatusRequest();
        request.setStatus(OrderStatus.SHIPPING);
        request.setShippingCarrier("Giao nhanh");
        request.setTrackingNumber("VN-2");
        var token = new UsernamePasswordAuthenticationToken(admin.getEmail(), null);
        assertThatThrownBy(() -> service.updateAdminOrderStatus(token, order.getId(), request))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        assertThat(order.getShippingCarrier()).isEqualTo("Cửa hàng tự giao");
        assertThat(order.getTrackingNumber()).isNull();
    }

    @Test
    void cannotSkipShipping() {
        assertThatThrownBy(() -> change(OrderStatus.DELIVERED)).isInstanceOf(ResponseStatusException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PREPARING);
    }

    @Test
    void unpaidOrdersCannotBeReleasedByAnAdmin() {
        order = create(OrderStatus.PENDING_PAYMENT, PaymentStatus.PENDING);
        assertThatThrownBy(() -> change(OrderStatus.PREPARING)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void directStatusChangeCannotBypassCancellationApproval() {
        assertThatThrownBy(() -> change(OrderStatus.CANCELLED)).isInstanceOf(ResponseStatusException.class);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PREPARING);
    }

    @Test
    void onlyPaidNonCancelledOrdersCountTowardsRevenue() {
        create(OrderStatus.PENDING_PAYMENT, PaymentStatus.PENDING);
        create(OrderStatus.DELIVERED, PaymentStatus.REVIEW_REQUIRED);
        create(OrderStatus.CANCELLED, PaymentStatus.REFUND_PENDING);
        var stats = revenue.getRevenueStats(LocalDate.now(), LocalDate.now());
        assertThat(stats.getCountedOrders()).isOne();
        assertThat(stats.getCancelledOrders()).isOne();
        assertThat(stats.getTotalRevenue()).isEqualByComparingTo(BigDecimal.TEN);
    }
}
