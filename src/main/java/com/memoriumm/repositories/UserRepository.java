package com.memoriumm.repositories;

import com.memoriumm.entities.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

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
    @Query("""
    SELECT u FROM User u
    WHERE u.uuid <> :userID
    AND (
        LOWER(u.name) LIKE LOWER(CONCAT('%', :query, '%'))
        OR LOWER(u.username) LIKE LOWER(CONCAT('%', :query, '%'))
    )
    ORDER BY u.username ASC
    """)
    Page<User> findUserByNameOrUsername(
            @Param("userID") UUID userID,
            @Param("query") String query,
            Pageable pageable
    );
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT u FROM User u
        WHERE u.uuid = :userID
        """)
    Optional<User> findUserForUpdate(@Param("userID") UUID userID);
    @Query("""
    SELECT f.uuid FROM User u
    JOIN u.following f
    WHERE u.uuid = :userID
    """)
    Set<UUID> findFollowingIds(@Param("userID") UUID userID);
    @Query("""
    SELECT f FROM User u
    JOIN u.followers f
    WHERE u.uuid = :userID
    ORDER BY f.username ASC
    """)
    Page<User> findFollowers(
            @Param("userID") UUID userID,
            Pageable pageable
    );

    @Query("""
    SELECT f FROM User u
    JOIN u.following f
    WHERE u.uuid = :userID
    ORDER BY f.username ASC
    """)
    Page<User> findFollowing(
            @Param("userID") UUID userID,
            Pageable pageable
    );
}
