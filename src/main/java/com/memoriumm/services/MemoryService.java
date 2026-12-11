package com.memoriumm.services;

import com.memoriumm.dtos.MemoryResponseDTO;
import com.memoriumm.dtos.TagResponseDTO;
import com.memoriumm.dtos.UpdateMemoryDTO;
import com.memoriumm.dtos.UserMemoryResponse;
import com.memoriumm.entities.Memory;
import com.memoriumm.entities.Tag;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.enums.TagType;
import com.memoriumm.exception.*;
import com.memoriumm.mappers.MemoryMapper;
import com.memoriumm.repositories.MemoryRepository;
import com.memoriumm.repositories.TagRepository;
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
import java.util.stream.Collectors;

@Service
@Slf4j
public class MemoryService {

    private final MemoryRepository repository;
    private final UserRepository userRepository;
    private final TagRepository tagRepository;
    private final S3Service s3Service;
    private final MemoryMapper mapper;

    public MemoryService(
            MemoryRepository repository,
            UserRepository userRepository,
            TagRepository tagRepository,
            S3Service s3Service,
            MemoryMapper mapper
    ) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.tagRepository = tagRepository;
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

    private Set<Tag> resolveTags(Set<Integer> tagIds, UUID userID) {

        if (tagIds == null || tagIds.isEmpty()) {
            return new HashSet<>();
        }

        List<Tag> tags = tagRepository.findAllById(tagIds);

        if (tags.size() != tagIds.size()) {
            throw new IllegalArgumentException("Uma ou mais tags não existem");
        }

        for (Tag tag : tags) {

            if (tag.getVisibility() == TagType.DEFAULT
                    || tag.getVisibility() == TagType.COMMUNITY) {
                continue;
            }

            if (tag.getVisibility() == TagType.PRIVATE
                    && tag.getCreatedBy() != null
                    && tag.getCreatedBy().getUuid().equals(userID)) {
                continue;
            }

            throw new AccessDeniedException("Você não pode utilizar esta tag");
        }

        return new HashSet<>(tags);
    }

    @Transactional
    public MemoryResponseDTO publish(
            UUID userID,
            String title,
            MultipartFile photo,
            String description,
            PrivacyTypes visibility,
            Set<Integer> tagIds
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
        memory.setTags(resolveTags(tagIds, userID));

        Memory savedMemory = repository.save(memory);

        return mapper.toDTO(savedMemory, userID);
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

        return mapper.toDTO(memory, viewerID);
    }

    @Transactional(readOnly = true)
    public Set<UserMemoryResponse> getAllUserMemories(UUID userID) {

        requireOwner(userID);

        Set<UUID> favoriteIds = userRepository.findFavoriteIds(userID);

        Set<UserMemoryResponse> memories = new LinkedHashSet<>();

        for (Memory memory : repository
                .findAllByUser_UuidOrderByCreatedAtDesc(userID)) {

            boolean favorited = favoriteIds.contains(memory.getUuid());

            memories.add(
                    mapper.toDTOUserMemory(memory, userID, favorited)
            );
        }

        return memories;
    }

    @Transactional(readOnly = true)
    public Set<MemoryResponseDTO> getAllUserProfileMemories(
            UUID id,
            UUID viewerID
    ) {

        requireOwner(viewerID);

        if (!userRepository.existsById(id)) {
            throw new UserNotFoundException();
        }

        Set<MemoryResponseDTO> memories = new LinkedHashSet<>();

        for (Memory memory : repository
                .findAllByUser_UuidOrderByCreatedAtDesc(id)) {

            if (canViewMemory(memory, viewerID)) {
                memories.add(mapper.toDTO(memory, viewerID));
            }
        }

        return memories;
    }

    @Transactional(readOnly = true)
    public Set<MemoryResponseDTO> getAllMemories(UUID viewerID) {

        requireOwner(viewerID);

        return repository.findForYouMemories(
                        viewerID,
                        PrivacyTypes.PUBLIC,
                        PrivacyTypes.PUBLIC
                )
                .stream()
                .map(memory -> mapper.toDTO(memory, viewerID))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Transactional(readOnly = true)
    public Set<MemoryResponseDTO> getAllFollowingMemories(UUID viewerID) {

        requireOwner(viewerID);

        return repository
                .findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDesc(
                        PrivacyTypes.PUBLIC,
                        viewerID
                )
                .stream()
                .map(memory -> mapper.toDTO(memory, viewerID))
                .collect(Collectors.toCollection(LinkedHashSet::new));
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

        if (dto.tagIds() != null) {
            Set<Tag> tags = resolveTags(dto.tagIds(), userID);

            memory.getTags().clear();
            memory.getTags().addAll(tags);
        }

        Memory updatedMemory = repository.save(memory);

        return mapper.toDTO(updatedMemory, userID);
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

    @Transactional
    public MemoryResponseDTO likeMemory(UUID userID, UUID memoryID) {

        requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        memory.getLikes().add(user);

        Memory likedMemory = repository.save(memory);

        return mapper.toDTO(likedMemory, userID);
    }

    @Transactional
    public MemoryResponseDTO unlikeMemory(UUID userID, UUID memoryID) {

        requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        memory.getLikes().remove(user);

        Memory unlikedMemory = repository.save(memory);

        return mapper.toDTO(unlikedMemory, userID);
    }

    @Transactional
    public MemoryResponseDTO autumnHypeMemory(UUID userID, UUID memoryID) {

        requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        memory.getAutumnHypes().add(user);

        Memory autumnHypedMemory = repository.save(memory);

        return mapper.toDTO(autumnHypedMemory, userID);
    }

    @Transactional
    public MemoryResponseDTO undoAutumnHypeMemory(UUID userID, UUID memoryID) {

        requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        memory.getAutumnHypes().remove(user);

        Memory removedAutumnHypedMemory = repository.save(memory);

        return mapper.toDTO(removedAutumnHypedMemory, userID);
    }

    @Transactional
    public UserMemoryResponse favoriteMemory(UUID userID, UUID memoryID) {

        requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        user.getFavorites().add(memory);

        userRepository.save(user);

        return mapper.toDTOUserMemory(memory, userID, true);
    }

    @Transactional
    public UserMemoryResponse undoFavoriteMemory(UUID userID, UUID memoryID) {

        requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        user.getFavorites().remove(memory);

        return mapper.toDTOUserMemory(memory, userID, false);
    }

    @Transactional(readOnly = true)
    public Set<UserMemoryResponse> getAllUserFavoriteMemories(UUID userID) {

        requireOwner(userID);

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        return user.getFavorites().stream()
                .filter(memory -> canViewMemory(memory, userID))
                .sorted(Comparator.comparing(Memory::getCreatedAt).reversed())
                .map(memory -> mapper.toDTOUserMemory(memory, userID, true))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Transactional
    public UserMemoryResponse pinMemory(UUID userID, UUID memoryID) {

        requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        requireOwner(memory.getUser().getUuid());

        memory.setPinned(true);

        repository.save(memory);

        boolean favorited = userRepository.findFavoriteIds(userID)
                .contains(memoryID);

        return mapper.toDTOUserMemory(memory, userID, favorited);
    }

    @Transactional
    public UserMemoryResponse undoPinMemory(UUID userID, UUID memoryID) {

        requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        requireOwner(memory.getUser().getUuid());

        memory.setPinned(false);

        repository.save(memory);

        boolean favorited = userRepository.findFavoriteIds(userID)
                .contains(memoryID);

        return mapper.toDTOUserMemory(memory, userID, favorited);
    }

    @Transactional(readOnly = true)
    public Set<UserMemoryResponse> getAllUserPinnedMemories(UUID userID) {

        requireOwner(userID);

        Set<UUID> favoriteIds = userRepository.findFavoriteIds(userID);

        return repository
                .findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDesc(userID)
                .stream()
                .map(memory -> mapper.toDTOUserMemory(
                        memory,
                        userID,
                        favoriteIds.contains(memory.getUuid())
                ))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

}