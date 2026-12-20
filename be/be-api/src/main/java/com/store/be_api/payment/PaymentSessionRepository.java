package com.store.be_api.payment;

import java.util.Optional;
import java.util.UUID;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

public interface PaymentSessionRepository extends JpaRepository<PaymentSession, UUID> {
    interface PendingLink {
        Long getPayosOrderCode();
        java.math.BigDecimal getTotal();
        OffsetDateTime getExpiresAt();
        String getCheckoutUrl();
    }

    @Query("select s.payosOrderCode as payosOrderCode,s.total as total,s.expiresAt as expiresAt,s.checkoutUrl as checkoutUrl "
            + "from PaymentSession s where s.user.id=?1 and s.holdKey is not null order by s.createdAt desc")
    List<PendingLink> pendingLinks(UUID userId);
    Optional<PaymentSession> findByHoldKey(String holdKey);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update PaymentSession s set s.checkoutUrl = ?2 where s.payosOrderCode = ?1 and s.holdKey is not null")
    int attachLink(Long code, String url);

    @Query("select s.payosOrderCode from PaymentSession s where s.nextCheckAt <= ?1 order by s.nextCheckAt")
    List<Long> dueCodes(OffsetDateTime now, org.springframework.data.domain.Pageable limit);

    @Transactional
    @Modifying
    @Query("update PaymentSession s set s.nextCheckAt = ?3 where s.payosOrderCode = ?1 and s.nextCheckAt <= ?2")
    int claimCheck(Long code, OffsetDateTime now, OffsetDateTime retryAt);

    // Read only scalars before contacting PayOS. Load the entity first under lock.
    interface Summary {
        UUID getUserId();
        PaymentSessionStatus getStatus();
        UUID getCompletedOrderId();
        java.math.BigDecimal getTotal();
        OffsetDateTime getExpiresAt();
    }

    @Query("select s.user.id as userId, s.status as status, s.completedOrderId as completedOrderId, "
            + "s.total as total, s.expiresAt as expiresAt from PaymentSession s where s.payosOrderCode = ?1")
    Optional<Summary> findSummaryByPayosOrderCode(Long code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from PaymentSession s where s.payosOrderCode = ?1")
    Optional<PaymentSession> lockByPayosOrderCode(Long code);
}
