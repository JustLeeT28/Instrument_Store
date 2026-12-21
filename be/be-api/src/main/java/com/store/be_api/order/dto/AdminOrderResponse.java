package com.store.be_api.order.dto;

import com.store.be_api.order.OrderStatus;
public class AdminOrderResponse {
    @lombok.Getter @lombok.Setter
    private com.store.be_api.order.ShippingDetails delivery;
    @lombok.Getter @lombok.Setter
    private boolean cancellationPending;
    @lombok.Getter @lombok.Setter
    private com.store.be_api.order.PaymentStatus paymentStatus;
    @lombok.Getter @lombok.Setter
    private java.util.List<OrderStatus> allowedStatuses;
    @lombok.Getter @lombok.Setter
    private String shippingCarrier;
    @lombok.Getter @lombok.Setter
    private String trackingNumber;
    private String id;
    private String orderCode;
    private String customerName;
    private String customerEmail;
    private OrderStatus status;
    private double subtotal;
    private double discountAmount;
    private double shippingFee;
    private double total;
    private String paymentMethod;
    private String createdAt;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public void setOrderCode(String orderCode) {
        this.orderCode = orderCode;
    }

    public String getCustomerName() {
        return customerName;
    }

    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    public String getCustomerEmail() {
        return customerEmail;
    }

    public void setCustomerEmail(String customerEmail) {
        this.customerEmail = customerEmail;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public double getSubtotal() {
        return subtotal;
    }

    public void setSubtotal(double subtotal) {
        this.subtotal = subtotal;
    }

    public double getDiscountAmount() {
        return discountAmount;
    }

    public void setDiscountAmount(double discountAmount) {
        this.discountAmount = discountAmount;
    }

    public double getShippingFee() {
        return shippingFee;
    }

    public void setShippingFee(double shippingFee) {
        this.shippingFee = shippingFee;
    }

    public double getTotal() {
        return total;
    }

    public void setTotal(double total) {
        this.total = total;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }
}
