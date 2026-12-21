package com.store.be_api.cart;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.store.be_api.user.User;

public interface CartRepository extends JpaRepository<Cart, UUID> {
    @org.springframework.data.jpa.repository.Query(value = "select id from carts where user_id = ?1 for update", nativeQuery = true)
    Optional<UUID> lockCart(UUID userId);

    interface CheckoutLine {
        UUID getCartItemId();
        UUID getProductId();
        int getQuantity();
    }

    @org.springframework.data.jpa.repository.Query("select i.id as cartItemId, i.product.id as productId, "
            + "i.quantity as quantity from CartItem i where i.cart.user.id = ?1 and i.product.id in ?2")
    java.util.List<CheckoutLine> checkoutLines(UUID userId, java.util.Set<UUID> productIds);

    Optional<Cart> findByUser(User user);
}
