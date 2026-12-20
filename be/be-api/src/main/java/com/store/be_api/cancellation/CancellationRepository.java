package com.store.be_api.cancellation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CancellationRepository extends JpaRepository<Cancellation, UUID> {
    boolean existsByActiveOrderId(UUID orderId);
    boolean existsByRefundRef(String refundRef);
    long countByStatusIn(List<Cancellation.Status> statuses);
    List<Cancellation> findByOrderIdOrderByRequestedAtDesc(UUID orderId);
    Page<Cancellation> findByStatusInOrderByRequestedAtDesc(List<Cancellation.Status> statuses, Pageable page);

    @Query("select c.order.id from Cancellation c where c.id = ?1")
    Optional<UUID> orderIdFor(UUID id);
}
