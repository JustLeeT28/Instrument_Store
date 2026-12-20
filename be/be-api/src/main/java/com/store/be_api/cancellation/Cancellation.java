package com.store.be_api.cancellation;

import com.store.be_api.order.Order;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "cancellation_requests")
@Getter
@Setter
public class Cancellation {
    public enum Status { REQUESTED, REJECTED, REFUND_PENDING, REFUNDED, CANCELLED }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id") private Order order;
    private UUID activeOrderId;
    private UUID customerId;
    private String reason;
    private String note;
    @Column(columnDefinition = "text") private String bankCipher;
    private BigDecimal amount;
    @Enumerated(EnumType.STRING) private Status status = Status.REQUESTED;
    private OffsetDateTime requestedAt = OffsetDateTime.now();
    private OffsetDateTime reviewedAt;
    private UUID reviewedBy;
    private String rejectionReason;
    private String refundRef;
    private OffsetDateTime refundedAt;
    private UUID refundedBy;
    @Column(columnDefinition = "text") private String receiptCipher;
}
