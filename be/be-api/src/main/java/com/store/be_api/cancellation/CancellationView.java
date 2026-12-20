package com.store.be_api.cancellation;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record CancellationView(UUID id, UUID orderId, String orderCode, String status,
        String reason, String note, BigDecimal amount, String paymentMethod,
        String customerName, String customerEmail, Long payosOrderCode,
        OffsetDateTime requestedAt, OffsetDateTime reviewedAt, String rejectionReason,
        String refundRef, OffsetDateTime refundedAt, boolean hasReceipt, Bank bank,
        UUID reviewedBy, UUID refundedBy) {

    public record Bank(String bankName, String accountNumber, String holder) {}

    static CancellationView of(Cancellation c, boolean admin, Bank bank) {
        var o = c.getOrder();
        var user = admin ? o.getUser() : null;
        return new CancellationView(c.getId(), o.getId(), o.getDisplayOrderCode(), c.getStatus().name(),
                c.getReason(), c.getNote(), c.getAmount(), o.getPaymentMethod(),
                user == null ? null : user.getFullName(), user == null ? null : user.getEmail(),
                admin ? o.getPayosOrderCode() : null, c.getRequestedAt(), c.getReviewedAt(),
                c.getRejectionReason(), c.getRefundRef(), c.getRefundedAt(),
                admin && c.getReceiptCipher() != null, bank, admin ? c.getReviewedBy() : null,
                admin ? c.getRefundedBy() : null);
    }
}
