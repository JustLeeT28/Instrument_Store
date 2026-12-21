package com.store.be_api.order.dto;

import java.util.List;

import com.store.be_api.order.OrderStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderResponse {
    private com.store.be_api.order.ShippingDetails delivery;
    private String shippingCarrier;
    private String trackingNumber;
    private List<Event> history;

    public record Event(OrderStatus status, com.store.be_api.order.PaymentStatus paymentStatus,
                        String event, java.time.OffsetDateTime changedAt) {}

    private String id;
    private String orderCode;
    private String couponCode;
    private OrderStatus status;
    private com.store.be_api.order.PaymentStatus paymentStatus;
    private double subtotal;
    private double discountAmount;
    private double shippingFee;
    private double total;
    private String paymentMethod;
    private String createdAt;
    private List<OrderItemResponse> items;
}
