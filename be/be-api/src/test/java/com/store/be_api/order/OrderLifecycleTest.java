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

    @Autowired org.springframework.jdbc.core.JdbcTemplate db;

    @Test
    void dashboardUsesVietnamBoundariesAndAvoidsCountingAnOrderPerItem() {
        var day = LocalDate.of(2035,1,2);
        var midnight = day.atStartOfDay(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toOffsetDateTime();
        for (var time : java.util.List.of(midnight.minusSeconds(1),midnight,midnight.plusDays(1))) {
            var placed = create(OrderStatus.DELIVERED,PaymentStatus.PAID);
            db.update("UPDATE orders SET created_at=? WHERE id=?",time,placed.getId());
            for (int i=1;i<=6;i++)
                db.update("INSERT INTO order_items(id,order_id,product_name,quantity,unit_price,line_total) VALUES(?,?,?,?,?,?)",
                        UUID.randomUUID(),placed.getId(),"Test "+i,i,1,i);
        }
        db.update("UPDATE orders SET created_at=? WHERE id=?",midnight,create(OrderStatus.SHIPPING,PaymentStatus.PENDING).getId());
        db.update("""
                INSERT INTO products(id,name,slug,base_price,rating_avg,review_count,stock_qty,reserved_qty,created_at,updated_at)
                VALUES(?,?,?,100,0,0,5,4,?,?)
                """,UUID.randomUUID(),"Piano",UUID.randomUUID().toString(),midnight,midnight);
        var stats = revenue.getRevenueStats(day,day);
        assertThat(stats.getTotalOrders()).isEqualTo(2);
        assertThat(stats.getTotalRevenue()).isEqualByComparingTo("10");
        assertThat(stats.getPrevious().orders()).isOne();
        assertThat(stats.getPrevious().soldItems()).isEqualTo(21);
        assertThat(stats.getDailyRevenue().getFirst().getPlaced()).isEqualTo(2);
        assertThat(stats.getSoldItems()).isEqualTo(21);
        assertThat(stats.getTopProducts()).hasSize(5);
        assertThat(stats.getTopProducts().getFirst().getQuantity()).isEqualTo(6);
        assertThat(stats.getInventory().available()).isOne();
        assertThat(stats.getInventory().low()).isOne();
        assertThatThrownBy(()->revenue.getRevenueStats(day,day.plusDays(366))).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void dashboardCountsDistinctStudentsAndOnlyNonCancelledSessions() {
        var day = LocalDate.of(2034,1,2);
        var midnight = day.atStartOfDay(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toOffsetDateTime();
        db.update("INSERT INTO music_teachers(id,name) VALUES(12,'Test')");
        db.update("INSERT INTO music_rooms(id,name) VALUES(12,'Test')");
        for (var course : db.queryForList("SELECT id FROM music_courses LIMIT 2",UUID.class)) {
            var enrollment = UUID.randomUUID();
            db.update("INSERT INTO music_enrollments(id,course_id,student_id,availability,created_at) VALUES(?,?,?,?,?)",
                    enrollment,course,admin.getId(),"Test",midnight);
            var original = UUID.randomUUID();
            for (boolean cancelled : new boolean[]{true,false})
                db.update("""
                        INSERT INTO music_lessons(id,enrollment_id,teacher,room,teacher_id,room_id,starts_at,ends_at,cancelled,makeup_for)
                        VALUES(?,?,'Test','Test',12,12,?,?,?,?)
                        """,cancelled?original:UUID.randomUUID(),enrollment,day.atTime(8,0),day.atTime(9,0),
                        cancelled,cancelled?null:original);
        }
        var data = revenue.getRevenueStats(day,day).getAcademy();
        assertThat(data.students()).isOne();
        assertThat(data.courses().stream().filter(c->c.registrations()==1 && c.students()==1
                && c.makeups()==1 && c.lessons()==1 && c.cancelled()==1)).hasSize(2);
    }

    @Test
    void onlyPaidNonCancelledOrdersCountTowardsRevenue() {
        create(OrderStatus.PENDING_PAYMENT, PaymentStatus.PENDING);
        create(OrderStatus.DELIVERED, PaymentStatus.REVIEW_REQUIRED);
        create(OrderStatus.CANCELLED, PaymentStatus.REFUND_PENDING);
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var stats = revenue.getRevenueStats(today,today);
        assertThat(stats.getCountedOrders()).isOne();
        assertThat(stats.getCancelledOrders()).isOne();
        assertThat(stats.getTotalRevenue()).isEqualByComparingTo(BigDecimal.TEN);
    }
}
