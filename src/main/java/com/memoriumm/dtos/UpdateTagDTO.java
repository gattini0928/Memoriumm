package com.memoriumm.dtos;

import com.memoriumm.enums.TagType;

public record UpdateTagDTO(
        String name,
        String icon,
        TagType visibility
) {
}
