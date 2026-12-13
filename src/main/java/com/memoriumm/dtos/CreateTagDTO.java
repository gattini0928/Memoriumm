package com.memoriumm.dtos;

import com.memoriumm.enums.TagType;

public record CreateTagDTO(
        String name,
        String icon,
        TagType vibisility
) {
}
