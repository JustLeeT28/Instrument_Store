package com.store.be_api.order.dto;

import com.store.be_api.order.OrderStatus;

import jakarta.validation.constraints.NotNull;
@lombok.Getter
@lombok.Setter
public class AdminUpdateOrderStatusRequest {
    private String shippingCarrier;
    private String trackingNumber;
    private boolean selfDelivery;
    private boolean codCollected;

    @NotNull
    private OrderStatus status;
}
