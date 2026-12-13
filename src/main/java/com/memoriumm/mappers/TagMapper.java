package com.memoriumm.mappers;

import com.memoriumm.dtos.TagResponseDTO;
import com.memoriumm.entities.Tag;
import org.springframework.stereotype.Component;

@Component
public class TagMapper {

    public TagResponseDTO toDTO(Tag tag) {
        return new TagResponseDTO(
                tag.getId(),
                tag.getName(),
                tag.getIcon(),
                tag.getVisibility()
        );
    }
}