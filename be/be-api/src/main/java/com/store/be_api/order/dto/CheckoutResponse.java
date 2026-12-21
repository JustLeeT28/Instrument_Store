package com.store.be_api.order.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CheckoutResponse {
    private java.util.UUID orderId;
    private String checkoutUrl;
    private Long payosOrderCode;
    private java.time.OffsetDateTime expiresAt;
}
