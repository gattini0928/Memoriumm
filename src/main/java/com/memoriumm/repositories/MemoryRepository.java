package com.memoriumm.repositories;

import com.memoriumm.entities.Memory;
import com.memoriumm.enums.PrivacyTypes;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface MemoryRepository extends JpaRepository<Memory, UUID> {

    List<Memory> findAllByUser_UuidOrderByCreatedAtDesc(UUID userID);

    List<Memory> findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDesc(UUID userID);

    @Query("""
    SELECT DISTINCT m FROM Memory m
    WHERE m.visibility = :visibility
    AND (
        m.user.privacy = :publicPrivacy
        OR m.user.uuid = :viewerID
        OR EXISTS (
            SELECT f FROM m.user.followers f
            WHERE f.uuid = :viewerID
        )
    )
    ORDER BY random()
    """)

    List<Memory> findForYouMemories(
            @Param("viewerID") UUID viewerID,
            @Param("visibility") PrivacyTypes visibility,
            @Param("publicPrivacy") PrivacyTypes publicPrivacy
    );

    List<Memory> findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDesc(
            PrivacyTypes visibility,
            UUID viewerID
    );
}
