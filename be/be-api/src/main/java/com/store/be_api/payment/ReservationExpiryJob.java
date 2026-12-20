package com.store.be_api.payment;

import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
public class ReservationExpiryJob {
    private final PaymentSessionRepository sessions;
    private final PayOSCheckoutService checkout;

    @Scheduled(fixedDelay = 30000, initialDelay = 30000)
    public void run() {
        checkDue(OffsetDateTime.now());
    }

    public void checkDue(OffsetDateTime now) {
        for (long code : sessions.dueCodes(now, PageRequest.of(0, 50))) {
            try {
                // Commit the short lease before HTTP. Other nodes can retry after a crash.
                if (sessions.claimCheck(code, now, now.plusMinutes(2)) == 1) {
                    checkout.reconcileExpired(code, now);
                }
            } catch (RuntimeException ex) {
                log.warn("PayOS {} needs reconciliation, retaining hold for retry ({})",
                        code, ex.getClass().getSimpleName());
            }
        }
    }
}
