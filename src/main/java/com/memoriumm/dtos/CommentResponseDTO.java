package com.memoriumm.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

public record CommentResponseDTO(
        UUID uuid,
        UserResponseDTO author,
        UUID memoryID,
        String text,
        LocalDateTime createdAt
) {
}