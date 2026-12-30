package com.memoriumm.repositories;

import com.memoriumm.entities.Memory;
import com.memoriumm.enums.PrivacyTypes;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface MemoryRepository extends JpaRepository<Memory, UUID> {
    List<Memory> findAllByUser_UuidOrderByCreatedAtDesc(UUID userID);
    Page<Memory> findAllByUser_UuidOrderByCreatedAtDescUuidDesc(
            UUID userID,
            Pageable pageable
    );
    Page<Memory> findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(
            UUID userID,
            Pageable pageable
    );
    @Query("""
        SELECT m.uuid FROM Memory m
        WHERE m.visibility = :visibility
        AND (
            m.user.privacy = :publicPrivacy
            OR m.user.uuid = :viewerID
            OR EXISTS (
                SELECT f FROM m.user.followers f
                WHERE f.uuid = :viewerID
            )
        )
        ORDER BY (
            SIZE(m.likes) * :likeWeight
            + SIZE(m.autumnHypes) * :hypeWeight
            + SIZE(m.comments) * :commentWeight
            + CASE WHEN EXISTS (
                SELECT f FROM m.user.followers f
                WHERE f.uuid = :viewerID
            ) THEN :followingWeight ELSE 0 END
        ) DESC,
        m.createdAt DESC,
        m.uuid DESC
        """)
    List<UUID> findForYouRanking(
            @Param("viewerID") UUID viewerID,
            @Param("visibility") PrivacyTypes visibility,
            @Param("publicPrivacy") PrivacyTypes publicPrivacy,
            @Param("likeWeight") long likeWeight,
            @Param("hypeWeight") long hypeWeight,
            @Param("commentWeight") long commentWeight,
            @Param("followingWeight") long followingWeight,
            Pageable pageable
    );
    Page<Memory> findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDescUuidDesc(
            PrivacyTypes visibility,
            UUID viewerID,
            Pageable pageable
    );
    @Query("""
            SELECT m FROM Memory m
            WHERE m.user.uuid = :userID
            AND (
                m.user.uuid = :viewerID
                OR (
                    m.visibility = :publicPrivacy
                    AND (
                        m.user.privacy = :publicPrivacy
                        OR EXISTS (
                            SELECT f FROM m.user.followers f
                            WHERE f.uuid = :viewerID
                        )
                    )
                )
            )
            ORDER BY m.createdAt DESC, m.uuid DESC
            """)
    Page<Memory> findVisibleProfileMemories(
            @Param("userID") UUID userID,
            @Param("viewerID") UUID viewerID,
            @Param("publicPrivacy") PrivacyTypes publicPrivacy,
            Pageable pageable
    );
    @Query("""
            SELECT m FROM User u
            JOIN u.favorites m
            WHERE u.uuid = :userID
            AND (
                m.user.uuid = :userID
                OR (
                    m.visibility = :publicPrivacy
                    AND (
                        m.user.privacy = :publicPrivacy
                        OR EXISTS (
                            SELECT f FROM m.user.followers f
                            WHERE f.uuid = :userID
                        )
                    )
                )
            )
            ORDER BY m.createdAt DESC, m.uuid DESC
            """)
    Page<Memory> findVisibleFavoriteMemories(
            @Param("userID") UUID userID,
            @Param("publicPrivacy") PrivacyTypes publicPrivacy,
            Pageable pageable
    );
    @Query("""
        SELECT m FROM Memory m
        WHERE m.uuid IN :memoryIDs
        AND m.visibility = :visibility
        AND (
            m.user.privacy = :publicPrivacy
            OR m.user.uuid = :viewerID
            OR EXISTS (
                SELECT f FROM m.user.followers f
                WHERE f.uuid = :viewerID
            )
        )
        """)
    List<Memory> findVisibleRankedMemories(
            @Param("memoryIDs") List<UUID> memoryIDs,
            @Param("viewerID") UUID viewerID,
            @Param("visibility") PrivacyTypes visibility,
            @Param("publicPrivacy") PrivacyTypes publicPrivacy
    );
}