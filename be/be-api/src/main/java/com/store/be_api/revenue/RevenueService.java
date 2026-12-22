package com.store.be_api.revenue;

import com.store.be_api.order.OrderStatus;
import com.store.be_api.order.PaymentStatus;
import com.store.be_api.revenue.dto.RevenueStatsResponse;
import com.store.be_api.revenue.dto.RevenueStatsResponse.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class RevenueService {
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String PAID = "o.payment_status='PAID' AND o.status NOT IN ('pending_payment','cancelled')";
    private final JdbcTemplate db;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public RevenueStatsResponse getRevenueStats(LocalDate requestedStartDate, LocalDate requestedEndDate) {
        LocalDate end = requestedEndDate == null ? LocalDate.now(VN) : requestedEndDate;
        if (end.getYear()<2 || end.getYear()>9999)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ngày kết thúc không hợp lệ.");
        LocalDate start = requestedStartDate == null ? end.minusDays(29) : requestedStartDate;
        long days = ChronoUnit.DAYS.between(start,end)+1;
        if (days<1 || days>366 || start.getYear()<2)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chọn từ 1 đến 366 ngày theo thứ tự thời gian.");

        LocalDate previousStart = start.minusDays(days);
        var from = midnight(start);
        var until = midnight(end.plusDays(1));
        var daily = new LinkedHashMap<LocalDate,DailyRevenue>();
        start.datesUntil(end.plusDays(1)).forEach(day ->
                daily.put(day,new DailyRevenue(day,BigDecimal.ZERO,0,0)));
        var stages = new EnumMap<OrderStatus,Integer>(OrderStatus.class);
        var result = RevenueStatsResponse.builder().startDate(start).endDate(end)
                .totalRevenue(BigDecimal.ZERO).grossRevenue(BigDecimal.ZERO).shipping(BigDecimal.ZERO)
                .totalDiscount(BigDecimal.ZERO).build();

        // Aggregate before joining line items so that each order contributes its amount only once.
        db.query("""
                SELECT CAST(created_at AT TIME ZONE 'Asia/Ho_Chi_Minh' AS DATE) AS day_vn,
                       status, payment_status, count(*) AS qty, sum(total) AS revenue,
                       sum(subtotal) AS gross, sum(discount_amount) AS discount, sum(shipping_fee) AS shipping
                FROM orders WHERE created_at>=? AND created_at<? GROUP BY day_vn,status,payment_status
                """, r -> {
            var status = OrderStatus.fromValue(r.getString("status"));
            var payment = PaymentStatus.valueOf(r.getString("payment_status"));
            var day = daily.get(r.getObject("day_vn",LocalDate.class));
            int count = r.getInt("qty");
            stages.merge(status,count,Integer::sum);
            day.setPlaced(day.getPlaced()+count);
            result.setTotalOrders(result.getTotalOrders()+count);
            if (payment==PaymentStatus.REFUND_PENDING) result.setPendingRefunds(result.getPendingRefunds()+count);
            if (payment==PaymentStatus.REVIEW_REQUIRED) result.setReviewOrders(result.getReviewOrders()+count);
            if (payment!=PaymentStatus.PAID || status==OrderStatus.CANCELLED || status==OrderStatus.PENDING_PAYMENT) return;
            var amount = r.getBigDecimal("revenue");
            day.setOrders(day.getOrders()+count);
            day.setRevenue(day.getRevenue().add(amount));
            result.setCountedOrders(result.getCountedOrders()+count);
            result.setTotalRevenue(result.getTotalRevenue().add(amount));
            result.setGrossRevenue(result.getGrossRevenue().add(r.getBigDecimal("gross")));
            result.setShipping(result.getShipping().add(r.getBigDecimal("shipping")));
            result.setTotalDiscount(result.getTotalDiscount().add(r.getBigDecimal("discount")));
        },from,until);
        result.setCancelledOrders(stages.getOrDefault(OrderStatus.CANCELLED,0));
        result.setStages(Arrays.stream(OrderStatus.values())
                .map(status->new Stage(status.getValue(),status.getLabel(),stages.getOrDefault(status,0))).toList());
        result.setDailyRevenue(List.copyOf(daily.values()));
        result.setAverageOrderValue(result.getCountedOrders()==0 ? BigDecimal.ZERO :
                result.getTotalRevenue().divide(BigDecimal.valueOf(result.getCountedOrders()),2,RoundingMode.HALF_UP));

        var products = db.query("""
                SELECT i.product_name, sum(i.quantity) AS qty, sum(i.line_total) AS sales,
                       sum(sum(i.quantity)) OVER () AS units
                FROM order_items i JOIN orders o ON o.id=i.order_id
                WHERE o.created_at>=? AND o.created_at<? AND
                """ + PAID + " GROUP BY i.product_name ORDER BY qty DESC,sales DESC,i.product_name LIMIT 5",
                (r,i)->{
                    result.setSoldItems(r.getInt("units"));
                    return new TopProduct(r.getString("product_name"),r.getInt("qty"),r.getBigDecimal("sales"));
                },from,until);
        result.setTopProducts(products);
        result.setPrevious(db.queryForObject("""
                SELECT coalesce(sum(total),0),count(*),
                  (SELECT coalesce(sum(i.quantity),0) FROM order_items i JOIN orders o ON o.id=i.order_id
                   WHERE o.created_at>=? AND o.created_at<? AND
                """+PAID+") FROM orders o WHERE o.created_at>=? AND o.created_at<? AND "+PAID,
                (r,i)->new Comparison(previousStart,start.minusDays(1),r.getBigDecimal(1),r.getInt(2),r.getInt(3)),
                midnight(previousStart),from,midnight(previousStart),from));
        result.setInventory(inventory());
        result.setAcademy(academy(from,until));
        return result;
    }

    private static OffsetDateTime midnight(LocalDate date) {
        return date.atStartOfDay(VN).toOffsetDateTime();
    }

    private Inventory inventory() {
        var alerts = db.query("""
                SELECT name,stock_qty-reserved_qty AS free_qty FROM products
                WHERE stock_qty-reserved_qty<=3 ORDER BY free_qty,name,id LIMIT 5
                """,(r,i)->new Stock(r.getString(1),r.getInt(2)));
        return db.queryForObject("""
                SELECT count(*),coalesce(sum(stock_qty-reserved_qty),0),coalesce(sum(reserved_qty),0),
                       count(CASE WHEN stock_qty=reserved_qty THEN 1 END),
                       count(CASE WHEN stock_qty-reserved_qty BETWEEN 1 AND 3 THEN 1 END)
                FROM products
                """,(r,i)->new Inventory(r.getInt(1),r.getInt(2),r.getInt(3),r.getInt(4),r.getInt(5),alerts));
    }

    private Academy academy(OffsetDateTime from, OffsetDateTime until) {
        // Lesson timestamps are local Vietnamese wall times. Registration timestamps carry an offset.
        var first = from.toLocalDateTime();
        var last = until.toLocalDateTime();
        var courses = db.query("""
                SELECT c.title,
                       count(DISTINCT CASE WHEN e.created_at>=? AND e.created_at<? THEN e.id END),
                       count(DISTINCT CASE WHEN NOT l.cancelled THEN e.student_id END),
                       count(CASE WHEN NOT l.cancelled THEN 1 END),
                       count(CASE WHEN NOT l.cancelled AND l.makeup_for IS NOT NULL THEN 1 END),
                       count(CASE WHEN l.cancelled THEN 1 END)
                FROM music_courses c LEFT JOIN music_enrollments e ON e.course_id=c.id
                LEFT JOIN music_lessons l ON l.enrollment_id=e.id AND l.starts_at>=? AND l.starts_at<?
                GROUP BY c.id,c.title ORDER BY c.title
                """,(r,i)->new Course(r.getString(1),r.getInt(2),r.getInt(3),r.getInt(4),r.getInt(5),r.getInt(6)),
                from,until,first,last);
        int students = db.queryForObject("""
                SELECT count(DISTINCT e.student_id) FROM music_lessons l JOIN music_enrollments e ON l.enrollment_id=e.id
                WHERE NOT l.cancelled AND l.starts_at>=? AND l.starts_at<?
                """,Integer.class,first,last);
        return new Academy(students,courses);
    }
}
