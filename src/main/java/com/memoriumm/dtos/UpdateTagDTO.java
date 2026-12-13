package com.memoriumm.dtos;

import com.memoriumm.entities.Tag;
import com.memoriumm.enums.TagType;

public record UpdateTagDTO(
        String name,
        String icon,
        TagType visibility
) {
}
