package com.memoriumm.dtos;

import com.memoriumm.enums.PrivacyTypes;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

public record UserMemoryResponse(
        UUID uuid,
        UserResponseDTO author,
        String title,
        String photo,
        String description,
        PrivacyTypes visibility,
        boolean pinned,
        long likesCount,
        long autumnHypesCount,
        long commentsCount,
        boolean liked,
        boolean autumnHyped,
        boolean favorited,
        LocalDateTime createdAt,
        Set<TagResponseDTO> tags
) {
}
