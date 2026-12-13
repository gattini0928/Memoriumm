package com.memoriumm.services;

import com.memoriumm.dtos.CommentResponseDTO;
import com.memoriumm.entities.Comment;
import com.memoriumm.entities.Memory;
import com.memoriumm.entities.User;
import com.memoriumm.exception.MemoryNotFoundException;
import com.memoriumm.exception.UserNotFoundException;
import com.memoriumm.mappers.CommentMapper;
import com.memoriumm.repositories.CommentRepository;
import com.memoriumm.repositories.MemoryRepository;
import com.memoriumm.repositories.UserRepository;
import com.memoriumm.utils.MemoryAccess;
import com.memoriumm.utils.RequireOwner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class CommentService {

    private final CommentRepository repository;
    private final CommentMapper mapper;
    private final MemoryRepository memoryRepository;
    private final UserRepository userRepository;

    public CommentService(CommentRepository repository,
                          CommentMapper mapper,
                          MemoryRepository memoryRepository,
                          UserRepository userRepository) {
        this.repository = repository;
        this.mapper = mapper;
        this.memoryRepository = memoryRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public CommentResponseDTO publish(
            UUID userID,
            UUID memoryID,
            String text
    ) {

        RequireOwner.requireOwner(userID);

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        Memory memory = memoryRepository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!MemoryAccess.canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        if (text == null || text.isBlank()
                || text.length() > 500) {
            throw new IllegalArgumentException("O comentário deve conter entre 1 e 500 caracteres.");
        }

        Comment comment = new Comment();

        comment.setUser(user);
        comment.setMemory(memory);
        comment.setText(text);

        Comment newComment = repository.save(comment);

        return mapper.toDTO(newComment);

    }



}
