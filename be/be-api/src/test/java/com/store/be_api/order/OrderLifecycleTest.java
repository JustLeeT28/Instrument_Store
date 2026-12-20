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
    void cancellationRecordsRefundDueWithoutClaimingRefund() {
        change(OrderStatus.CANCELLED);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.REFUND_PENDING);
        assertThat(order.allowedAdminStatuses()).isEmpty();
        assertThat(history.findByOrderIdOrderByChangedAtAsc(order.getId())).hasSize(1);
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
