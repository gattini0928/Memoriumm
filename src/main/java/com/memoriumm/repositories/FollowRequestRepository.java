package com.memoriumm.repositories;

import com.memoriumm.entities.FollowRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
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

    List<FollowRequest> findAllByRecipient_Uuid(UUID recipientId);
    List<FollowRequest> findAllByRequester_Uuid(UUID requesterId);
}