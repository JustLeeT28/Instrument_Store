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
    @org.springframework.data.jpa.repository.Query("""
        select o from Order o left join o.user u
        where (:status is null or o.status = :status)
        and (:q = '' or locate(:q, lower(coalesce(o.orderCode, concat('ord-', substring(cast(o.id as string), 1, 8))))) > 0
             or locate(:q, lower(o.trackingNumber)) > 0 or locate(:q, lower(o.shippingCarrier)) > 0
             or locate(:q, lower(u.fullName)) > 0 or locate(:q, lower(u.email)) > 0
             or locate(:q, lower(o.delivery.recipient)) > 0 or locate(:q, o.delivery.phone) > 0)
        """)
    Page<Order> searchAdmin(OrderStatus status, String q, Pageable pageable);

    interface StatusCount {
        OrderStatus getStatus();
        long getAmount();
    }

    @org.springframework.data.jpa.repository.Query("select o.status as status, count(o) as amount from Order o group by o.status")
    List<StatusCount> statusCounts();
    java.util.Optional<Order> findByPayosOrderCode(Long payosOrderCode);
    long countByUser(User user);

    List<Order> findByCreatedAtBetweenOrderByCreatedAtAsc(OffsetDateTime start, OffsetDateTime end);
}
