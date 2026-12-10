package com.memoriumm.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

public record FollowRequestDTO(
        UUID uuid,
        UserResponseDTO requester,
        LocalDateTime createdAt
) {
}