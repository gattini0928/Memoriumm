package com.memoriumm.mappers;

import com.memoriumm.dtos.CommentResponseDTO;
import com.memoriumm.entities.Comment;
import org.springframework.stereotype.Component;

@Component
public class CommentMapper {

    private final UserMapper userMapper;

    public CommentMapper(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public CommentResponseDTO toDTO(Comment comment) {
        return new CommentResponseDTO(
                comment.getUuid(),
                userMapper.toDTO(comment.getUser()),
                comment.getMemory().getUuid(),
                comment.getText(),
                comment.getCreatedAt()
        );
    }
}