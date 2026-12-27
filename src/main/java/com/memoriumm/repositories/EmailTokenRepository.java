package com.memoriumm.repositories;

import com.memoriumm.entities.EmailToken;
import com.memoriumm.enums.EmailTokenType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface EmailTokenRepository extends JpaRepository<EmailToken, UUID> {

    void deleteByUser_UuidAndTypeAndUsedAtIsNull(
            UUID userID,
            EmailTokenType type
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT t FROM EmailToken t
            WHERE t.tokenHash = :tokenHash
            AND t.type = :type
            """)
    Optional<EmailToken> findTokenForUpdate(
            @Param("tokenHash") String tokenHash,
            @Param("type") EmailTokenType type
    );
    @Query("""
        SELECT t.user.uuid FROM EmailToken t
        WHERE t.tokenHash = :tokenHash
        AND t.type = :type
        """)
    Optional<UUID> findTokenOwnerId(
            @Param("tokenHash") String tokenHash,
            @Param("type") EmailTokenType type
    );
    void deleteAllByUser_Uuid(UUID userID);
}