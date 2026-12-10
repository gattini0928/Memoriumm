package com.memoriumm.services;

import com.memoriumm.dtos.MemoryResponseDTO;
import com.memoriumm.entities.Memory;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.exception.*;
import com.memoriumm.mappers.MemoryMapper;
import com.memoriumm.repositories.MemoryRepository;
import com.memoriumm.repositories.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.Optional;
import java.util.UUID;

@Service
@Slf4j
public class MemoryService {

    private final MemoryRepository repository;
    private final UserRepository userRepository;
    private final S3Service s3Service;
    private final MemoryMapper mapper;

    public MemoryService(
            MemoryRepository repository,
            UserRepository userRepository,
            S3Service s3Service,
            MemoryMapper mapper
    ) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.s3Service = s3Service;
        this.mapper = mapper;
    }

    private void requireOwner(UUID userID) {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (!(authentication instanceof JwtAuthenticationToken jwt)
                || !userID.toString().equals(jwt.getToken().getSubject())) {

            throw new AccessDeniedException("Acesso negado");
        }
    }

    @Transactional
    public MemoryResponseDTO publish(
            UUID userID,
            String title,
            MultipartFile photo,
            String description,
            PrivacyTypes visibility
    ) {

        requireOwner(userID);

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        if (title == null || title.isBlank() || title.length() > 100) {
            throw new InvalidTitleException("Título inválido");
        }

        if (description == null || description.isBlank()
                || description.length() > 1000) {
            throw new InvalidDescriptionException("Descrição inválida");
        }

        if (visibility == null) {
            throw new InvalidVisibilityException("Visibilidade obrigatória");
        }

        String memoryPhoto = s3Service.uploadMemoryPicture(photo);

        registerUploadRollback(memoryPhoto);

        Memory memory = new Memory();

        memory.setUser(user);
        memory.setTitle(title);
        memory.setPhoto(memoryPhoto);
        memory.setDescription(description);
        memory.setVisibility(visibility);

        Memory savedMemory = repository.save(memory);

        return mapper.toDTO(savedMemory);
    }

    private void registerUploadRollback(String key) {

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {

                    @Override
                    public void afterCompletion(int status) {

                        if (status == STATUS_ROLLED_BACK) {
                            try {
                                s3Service.deletePicture(key);
                            } catch (RuntimeException e) {
                                log.error(
                                        "Erro ao excluir imagem órfã: " + key,
                                        e
                                );
                            }
                        }
                    }
                }
        );
    }

    public MemoryResponseDTO findMemoryByID(UUID id){

        Memory memory = repository.findById(id)
                .orElseThrow(MemoryNotFoundException::new);

        return mapper.toDTO(memory);

    }
}