package com.memoriumm.services;

import com.memoriumm.dtos.MemoryResponseDTO;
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
import com.memoriumm.utils.MemoryAccess;
import com.memoriumm.utils.RequireOwner;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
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

        RequireOwner.requireOwner(userID);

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

        return mapper.toDTO(savedMemory, userID, false);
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

    @Transactional(readOnly = true)
    public MemoryResponseDTO findMemoryByID(UUID id, UUID viewerID) {

        RequireOwner.requireOwner(viewerID);

        Memory memory = repository.findById(id)
                .orElseThrow(MemoryNotFoundException::new);

        if (!MemoryAccess.canViewMemory(memory, viewerID)) {
            throw new MemoryNotFoundException();
        }

        boolean favorited = userRepository.findFavoriteIds(viewerID)
                .contains(memory.getUuid());

        return mapper.toDTO(memory, viewerID, favorited);
    }

    @Transactional(readOnly = true)
    public Set<UserMemoryResponse> getAllUserMemories(UUID userID) {

        RequireOwner.requireOwner(userID);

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

        RequireOwner.requireOwner(viewerID);

        if (!userRepository.existsById(id)) {
            throw new UserNotFoundException();
        }

        Set<UUID> favoriteIds = userRepository.findFavoriteIds(viewerID);

        Set<MemoryResponseDTO> memories = new LinkedHashSet<>();

        for (Memory memory : repository
                .findAllByUser_UuidOrderByCreatedAtDesc(id)) {

            if (MemoryAccess.canViewMemory(memory, viewerID)) {

                memories.add(
                        mapper.toDTO(
                                memory,
                                viewerID,
                                favoriteIds.contains(memory.getUuid())
                        )
                );
            }
        }

        return memories;
    }

    @Transactional(readOnly = true)
    public Set<MemoryResponseDTO> getAllMemories(UUID viewerID) {

        RequireOwner.requireOwner(viewerID);

        Set<UUID> favoriteIds = userRepository.findFavoriteIds(viewerID);

        return repository.findForYouMemories(
                        viewerID,
                        PrivacyTypes.PUBLIC,
                        PrivacyTypes.PUBLIC
                )
                .stream()
                .map(memory -> mapper.toDTO(
                        memory,
                        viewerID,
                        favoriteIds.contains(memory.getUuid())
                ))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Transactional(readOnly = true)
    public Set<MemoryResponseDTO> getAllFollowingMemories(UUID viewerID) {

        RequireOwner.requireOwner(viewerID);

        Set<UUID> favoriteIds = userRepository.findFavoriteIds(viewerID);

        return repository
                .findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDesc(
                        PrivacyTypes.PUBLIC,
                        viewerID
                )
                .stream()
                .map(memory -> mapper.toDTO(
                        memory,
                        viewerID,
                        favoriteIds.contains(memory.getUuid())
                ))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Transactional
    public UserMemoryResponse updateMemory(
            UUID userID,
            UUID memoryID,
            UpdateMemoryDTO dto
    ) {

        RequireOwner.requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        RequireOwner.requireOwner(memory.getUser().getUuid());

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

        boolean favorited = userRepository.findFavoriteIds(userID)
                .contains(memoryID);

        return mapper.toDTOUserMemory(updatedMemory, userID, favorited);
    }

    @Transactional
    public void deleteMemory(UUID userID, UUID memoryID) {

        RequireOwner.requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        RequireOwner.requireOwner(memory.getUser().getUuid());

        repository.delete(memory);

        registerDeleteAfterCommit(memory.getPhoto());
    }

    @Transactional
    public MemoryResponseDTO likeMemory(UUID userID, UUID memoryID) {

        RequireOwner.requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!MemoryAccess.canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        memory.getLikes().add(user);

        Memory likedMemory = repository.save(memory);

        boolean favorited = userRepository.findFavoriteIds(userID)
                .contains(memoryID);

        return mapper.toDTO(likedMemory, userID, favorited);
    }

    @Transactional
    public MemoryResponseDTO unlikeMemory(UUID userID, UUID memoryID) {

        RequireOwner.requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!MemoryAccess.canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        memory.getLikes().remove(user);

        Memory unlikedMemory = repository.save(memory);

        boolean favorited = userRepository.findFavoriteIds(userID)
                .contains(memoryID);

        return mapper.toDTO(unlikedMemory, userID, favorited);
    }

    @Transactional
    public MemoryResponseDTO autumnHypeMemory(UUID userID, UUID memoryID) {

        RequireOwner.requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!MemoryAccess.canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        memory.getAutumnHypes().add(user);

        Memory autumnHypedMemory = repository.save(memory);

        boolean favorited = userRepository.findFavoriteIds(userID)
                .contains(memoryID);

        return mapper.toDTO(autumnHypedMemory, userID, favorited);
    }

    @Transactional
    public MemoryResponseDTO undoAutumnHypeMemory(UUID userID, UUID memoryID) {

        RequireOwner.requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!MemoryAccess.canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        memory.getAutumnHypes().remove(user);

        Memory removedAutumnHypedMemory = repository.save(memory);

        boolean favorited = userRepository.findFavoriteIds(userID)
                .contains(memoryID);

        return mapper.toDTO(removedAutumnHypedMemory, userID, favorited);
    }

    @Transactional
    public UserMemoryResponse favoriteMemory(UUID userID, UUID memoryID) {

        RequireOwner.requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!MemoryAccess.canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        user.getFavorites().add(memory);

        userRepository.save(user);

        return mapper.toDTOUserMemory(memory, userID, true);
    }

    @Transactional
    public UserMemoryResponse unfavoriteMemory(UUID userID, UUID memoryID) {

        RequireOwner.requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        if (!MemoryAccess.canViewMemory(memory, userID)) {
            throw new MemoryNotFoundException();
        }

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        user.getFavorites().remove(memory);

        return mapper.toDTOUserMemory(memory, userID, false);
    }

    @Transactional(readOnly = true)
    public Set<UserMemoryResponse> getAllUserFavoriteMemories(UUID userID) {

        RequireOwner.requireOwner(userID);

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        return user.getFavorites().stream()
                .filter(memory -> MemoryAccess.canViewMemory(memory, userID))
                .sorted(Comparator.comparing(Memory::getCreatedAt).reversed())
                .map(memory -> mapper.toDTOUserMemory(memory, userID, true))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Transactional
    public UserMemoryResponse pinMemory(UUID userID, UUID memoryID) {

        RequireOwner.requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        RequireOwner.requireOwner(memory.getUser().getUuid());

        memory.setPinned(true);

        repository.save(memory);

        boolean favorited = userRepository.findFavoriteIds(userID)
                .contains(memoryID);

        return mapper.toDTOUserMemory(memory, userID, favorited);
    }

    @Transactional
    public UserMemoryResponse unpinMemory(UUID userID, UUID memoryID) {

        RequireOwner.requireOwner(userID);

        Memory memory = repository.findById(memoryID)
                .orElseThrow(MemoryNotFoundException::new);

        RequireOwner.requireOwner(memory.getUser().getUuid());

        memory.setPinned(false);

        repository.save(memory);

        boolean favorited = userRepository.findFavoriteIds(userID)
                .contains(memoryID);

        return mapper.toDTOUserMemory(memory, userID, favorited);
    }

    @Transactional(readOnly = true)
    public Set<UserMemoryResponse> getAllUserPinnedMemories(UUID userID) {

        RequireOwner.requireOwner(userID);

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