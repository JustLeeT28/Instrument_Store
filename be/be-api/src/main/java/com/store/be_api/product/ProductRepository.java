package com.store.be_api.product;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, UUID> {
    @org.springframework.data.jpa.repository.Query(value = "select * from products where id = ?1 for update", nativeQuery = true)
    Optional<Product> lockById(UUID id);

	@Override
	@EntityGraph(attributePaths = {"brand", "category", "images"})
	java.util.List<Product> findAll();

	@Override
	@EntityGraph(attributePaths = {"brand", "category", "images"})
	Optional<Product> findById(UUID id);

	@EntityGraph(attributePaths = {"brand", "category", "images"})
	Optional<Product> findBySlug(String slug);

}
