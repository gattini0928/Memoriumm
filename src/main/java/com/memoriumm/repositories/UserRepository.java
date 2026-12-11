package com.memoriumm.repositories;

import com.memoriumm.entities.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    boolean existsByEmail(String email);
    boolean existsByUsername(String username);
    Optional<User> findByEmailOrUsername(String email, String username);
    @Query("""
    SELECT f.uuid FROM User u
    JOIN u.favorites f
    WHERE u.uuid = :userID
    """)
    Set<UUID> findFavoriteIds(@Param("userID") UUID userID);
}
