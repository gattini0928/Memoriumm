package com.memoriumm.dtos;

import com.memoriumm.enums.PrivacyTypes;
import org.springframework.web.multipart.MultipartFile;

import java.util.Set;

public record UpdateMemoryDTO(
        String title,
        MultipartFile photo,
        String description,
        PrivacyTypes visibility,
        Set<Integer> tagIds
) {
}
