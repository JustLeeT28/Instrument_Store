package com.store.be_api.payment;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

public interface PaymentSessionRepository extends JpaRepository<PaymentSession, UUID> {
    // Read only scalars before contacting PayOS. Load the entity first under lock.
    interface Summary {
        UUID getUserId();
        PaymentSessionStatus getStatus();
        UUID getCompletedOrderId();
        java.math.BigDecimal getTotal();
    }

    @Query("select s.user.id as userId, s.status as status, s.completedOrderId as completedOrderId, "
            + "s.total as total from PaymentSession s where s.payosOrderCode = ?1")
    Optional<Summary> findSummaryByPayosOrderCode(Long code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from PaymentSession s where s.payosOrderCode = ?1")
    Optional<PaymentSession> lockByPayosOrderCode(Long code);
}
