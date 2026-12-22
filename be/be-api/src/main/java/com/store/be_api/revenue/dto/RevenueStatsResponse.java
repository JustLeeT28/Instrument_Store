package com.store.be_api.revenue.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RevenueStatsResponse {
    private LocalDate startDate;
    private LocalDate endDate;
    private BigDecimal totalRevenue;
    private BigDecimal grossRevenue;
    private BigDecimal totalDiscount;
    private BigDecimal averageOrderValue;
    private int totalOrders;
    private int countedOrders;
    private int cancelledOrders;
    private int soldItems;
    private BigDecimal shipping;
    private int pendingRefunds;
    private int reviewOrders;
    private Comparison previous;
    private List<Stage> stages;
    private Inventory inventory;
    private Academy academy;

    public record Comparison(LocalDate startDate, LocalDate endDate, BigDecimal revenue, int orders, int soldItems) {}
    public record Stage(String status, String label, int count) {}
    public record Stock(String name, int available) {}
    public record Inventory(int products, int available, int reserved, int empty, int low, List<Stock> alerts) {}
    public record Course(String title, int registrations, int students, int lessons, int makeups, int cancelled) {}
    public record Academy(int students, List<Course> courses) {}

    private List<DailyRevenue> dailyRevenue;
    private List<TopProduct> topProducts;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyRevenue {
        private LocalDate date;
        private BigDecimal revenue;
        private int orders;
        private int placed;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TopProduct {
        private String productName;
        private int quantity;
        private BigDecimal revenue;
    }
}
