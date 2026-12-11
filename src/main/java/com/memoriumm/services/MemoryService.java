package com.memoriumm.services;

import com.memoriumm.dtos.MemoryResponseDTO;
import com.memoriumm.dtos.UpdateMemoryDTO;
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

import java.util.*;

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

    private void registerDeleteAfterCommit(String key) {

        if (key == null || key.isBlank()) {
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {

                    @Override
                    public void afterCommit() {

                        try {
                            s3Service.deletePicture(key);
                        } catch (RuntimeException e) {
                            log.error("Erro ao excluir imagem antiga: " + key, e);
                        }
                    }
                }
        );
    }

    private boolean canViewMemory(Memory memory, UUID viewerID) {

        User author = memory.getUser();

        if (author.getUuid().equals(viewerID)) {
            return true;
        }

        if (memory.getVisibility() != PrivacyTypes.PUBLIC) {
            return false;
        }

        if (author.getPrivacy() == PrivacyTypes.PUBLIC) {
            return true;
        }

        return author.getFollowers().stream()
                .anyMatch(follower -> follower.getUuid().equals(viewerID));
    }

    @Transactional(readOnly = true)
    public MemoryResponseDTO findMemoryByID(UUID id, UUID viewerID) {

        requireOwner(viewerID);

        Memory memory = repository.findById(id)
                .orElseThrow(MemoryNotFoundException::new);

        if (!canViewMemory(memory, viewerID)) {
            throw new MemoryNotFoundException();
        }

        return mapper.toDTO(memory);
    }

    @Transactional(readOnly = true)
    public Set<MemoryResponseDTO> getAllUserMemories(
            UUID id,
            UUID viewerID
    ) {

        requireOwner(viewerID);

        if (!userRepository.existsById(id)) {
            throw new UserNotFoundException();
        }

        Set<MemoryResponseDTO> memories = new HashSet<>();

        for (Memory memory : repository.findAllByUser_Uuid(id)) {

            if (canViewMemory(memory, viewerID)) {
                memories.add(mapper.toDTO(memory));
            }
        }

        return memories;
    }


    @Transactional(readOnly = true)
    public List<MemoryResponseDTO> getAllMemories(UUID viewerID) {

        requireOwner(viewerID);

        return repository.findForYouMemories(
                        viewerID,
                        PrivacyTypes.PUBLIC,
                        PrivacyTypes.PUBLIC
                )
                .stream()
                .map(mapper::toDTO)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MemoryResponseDTO> getAllFollowingMemories(UUID viewerID) {

        requireOwner(viewerID);

        return repository
                .findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDesc(
                        PrivacyTypes.PUBLIC,
                        viewerID
                )
                .stream()
                .map(mapper::toDTO)
                .toList();
    }

    @Transactional
    public MemoryResponseDTO updateMemory(
            UUID userID,
            UUID memoryID,
            UpdateMemoryDTO dto
    ) {

        requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        requireOwner(memory.getUser().getUuid());

        if (dto.title() != null) {

            if (dto.title().isBlank() || dto.title().length() > 100) {
                throw new InvalidTitleException("Título inválido");
            }

            memory.setTitle(dto.title());
        }

        if (dto.description() != null) {

            if (dto.description().isBlank()
                    || dto.description().length() > 1000) {
                throw new InvalidDescriptionException("Descrição inválida");
            }

            memory.setDescription(dto.description());
        }

        if (dto.visibility() != null) {
            memory.setVisibility(dto.visibility());
        }

        if (dto.photo() != null) {

            String oldMemoryPhoto = memory.getPhoto();

            String newMemoryPhoto =
                    s3Service.uploadMemoryPicture(dto.photo());

            registerUploadRollback(newMemoryPhoto);

            memory.setPhoto(newMemoryPhoto);

            registerDeleteAfterCommit(oldMemoryPhoto);
        }

        Memory updatedMemory = repository.save(memory);

        return mapper.toDTO(updatedMemory);
    }

    @Transactional
    public void deleteMemory(UUID userID, UUID memoryID) {

        requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        requireOwner(memory.getUser().getUuid());

        repository.delete(memory);

        registerDeleteAfterCommit(memory.getPhoto());
    }
}