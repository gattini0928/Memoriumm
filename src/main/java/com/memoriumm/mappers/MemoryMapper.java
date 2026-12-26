package com.memoriumm.mappers;

import com.memoriumm.dtos.MemoryResponseDTO;
import com.memoriumm.dtos.UserMemoryResponse;
import com.memoriumm.entities.Memory;
import com.memoriumm.enums.TagType;
import com.memoriumm.services.S3Service;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class MemoryMapper {

    private final UserMapper userMapper;
    private final S3Service s3Service;
    private final TagMapper tagMapper;

    public MemoryMapper(
            UserMapper userMapper,
            S3Service s3Service,
            TagMapper tagMapper
    ) {
        this.userMapper = userMapper;
        this.s3Service = s3Service;
        this.tagMapper = tagMapper;
    }

    public MemoryResponseDTO toDTO(Memory memory, UUID viewerID, boolean favorited) {

        return new MemoryResponseDTO(
                memory.getUuid(),
                userMapper.toDTO(memory.getUser()),
                memory.getTitle(),
                s3Service.generatePresignedUrl(memory.getPhoto()),
                memory.getDescription(),
                memory.getVisibility(),
                memory.isPinned(),
                memory.getLikes().size(),
                memory.getAutumnHypes().size(),
                memory.getComments().size(),
                memory.getLikes().stream()
                        .anyMatch(user -> user.getUuid().equals(viewerID)),
                memory.getAutumnHypes().stream()
                        .anyMatch(user -> user.getUuid().equals(viewerID)),
                favorited,
                memory.getCreatedAt(),
                memory.getTags()
                        .stream()
                        .filter(tag ->
                                tag.getVisibility() == TagType.DEFAULT
                                        || tag.getVisibility() == TagType.COMMUNITY
                                        || (
                                        tag.getVisibility() == TagType.PRIVATE
                                                && tag.getCreatedBy() != null
                                                && tag.getCreatedBy().getUuid().equals(viewerID)
                                )
                        )
                        .map(tagMapper::toDTO)
                        .collect(Collectors.toSet())
        );
    }

    public UserMemoryResponse toDTOUserMemory(
            Memory memory,
            UUID viewerID,
            boolean favorited
    ) {
        return new UserMemoryResponse(
                memory.getUuid(),
                userMapper.toDTO(memory.getUser()),
                memory.getTitle(),
                s3Service.generatePresignedUrl(memory.getPhoto()),
                memory.getDescription(),
                memory.getVisibility(),
                memory.isPinned(),
                memory.getLikes().size(),
                memory.getAutumnHypes().size(),
                memory.getComments().size(),

                memory.getLikes().stream()
                        .anyMatch(user -> user.getUuid().equals(viewerID)),

                memory.getAutumnHypes().stream()
                        .anyMatch(user -> user.getUuid().equals(viewerID)),

                favorited,

                memory.getCreatedAt(),

                memory.getTags().stream()
                        .filter(tag ->
                                tag.getVisibility() == TagType.DEFAULT
                                        || tag.getVisibility() == TagType.COMMUNITY
                                        || (tag.getVisibility() == TagType.PRIVATE
                                        && tag.getCreatedBy() != null
                                        && tag.getCreatedBy().getUuid().equals(viewerID))
                        )
                        .map(tagMapper::toDTO)
                        .collect(Collectors.toSet())
        );
    }
}