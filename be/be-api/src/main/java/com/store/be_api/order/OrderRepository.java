package com.store.be_api.order;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.store.be_api.user.User;

public interface OrderRepository extends JpaRepository<Order, UUID> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select o from Order o where o.id = ?1")
    java.util.Optional<Order> lockById(UUID id);

    Page<Order> findByUserOrderByCreatedAtDesc(User user, Pageable pageable);
    Page<Order> findByStatus(OrderStatus status, Pageable pageable);
    java.util.Optional<Order> findByPayosOrderCode(Long payosOrderCode);
    long countByUser(User user);

    List<Order> findByCreatedAtBetweenOrderByCreatedAtAsc(OffsetDateTime start, OffsetDateTime end);
    long countByStatus(OrderStatus status);
}
