package com.store.be_api.user;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);

    boolean existsByEmailIgnoreCase(String email);
    java.util.List<User> findTop2ByEmailIgnoreCase(String email);
}
