package com.store.be_api.order;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "order_status_history")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class OrderStatusHistory {
    @Id private UUID id;
    @Column(nullable = false) private UUID orderId;
    @Column(length = 32) private OrderStatus previousStatus;
    @Column(nullable = false, length = 32) private OrderStatus newStatus;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24) private PaymentStatus paymentStatus;
    private UUID actorId;
    @Column(nullable = false, length = 24) private String source;
    @Column(nullable = false) private OffsetDateTime changedAt;

    public OrderStatusHistory(Order order, OrderStatus previous, UUID actorId, String source) {
        this.id = UUID.randomUUID();
        this.orderId = order.getId();
        this.previousStatus = previous;
        this.newStatus = order.getStatus();
        this.paymentStatus = order.getPaymentStatus();
        this.actorId = actorId;
        this.source = source;
        this.changedAt = OffsetDateTime.now();
    }
}
