package com.memoriumm.mappers;

import com.memoriumm.dtos.MemoryResponseDTO;
import com.memoriumm.entities.Memory;
import com.memoriumm.services.S3Service;
import org.springframework.stereotype.Component;

@Component
public class MemoryMapper {

    private final UserMapper userMapper;
    private final S3Service s3Service;

    public MemoryMapper(UserMapper userMapper, S3Service s3Service) {
        this.userMapper = userMapper;
        this.s3Service =  s3Service;
    }

    public MemoryResponseDTO toDTO(Memory memory) {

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
                memory.getCreatedAt()
        );
    }
}