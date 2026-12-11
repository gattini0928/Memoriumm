package com.memoriumm.dtos;

import com.memoriumm.enums.PrivacyTypes;
import org.springframework.web.multipart.MultipartFile;

public record UpdateMemoryDTO(
        String title,
        MultipartFile photo,
        String description,
        PrivacyTypes visibility
) {
}
