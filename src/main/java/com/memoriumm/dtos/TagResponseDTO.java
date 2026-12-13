package com.memoriumm.dtos;

import com.memoriumm.enums.TagType;

public record TagResponseDTO(
        Integer id,
        String name,
        String icon,
        TagType visibility
) {
}
