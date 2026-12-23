package com.store.be_api.review;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.stereotype.Repository;

@Repository
public interface ReviewRepository extends JpaRepository<Review, UUID> {
    @EntityGraph(attributePaths = {"user", "product"})
    List<Review> findByProductIdInOrderByCreatedAtDesc(List<UUID> productIds);

    List<Review> findByProductIdOrderByCreatedAtDesc(UUID productId);
}
