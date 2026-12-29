package com.memoriumm.repositories;

import com.memoriumm.entities.FollowRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface FollowRequestRepository
        extends JpaRepository<FollowRequest, UUID> {

    boolean existsByRequester_UuidAndRecipient_Uuid(
            UUID requesterId,
            UUID recipientId
    );

    void deleteByRequester_UuidAndRecipient_Uuid(
            UUID requesterId,
            UUID recipientId
    );

    Page<FollowRequest> findAllByRecipient_UuidOrderByCreatedAtDescUuidDesc(UUID recipientId, Pageable pageable);
    @Query("""
    SELECT f.recipient.uuid FROM FollowRequest f
    WHERE f.requester.uuid = :userID
    """)
    Set<UUID> findRequestedIds(@Param("userID") UUID userID);


}