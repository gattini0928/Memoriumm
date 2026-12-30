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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Slf4j
public class MemoryService {

    private final MemoryRepository repository;
    private final UserRepository userRepository;
    private final TagRepository tagRepository;
    private final S3Service s3Service;
    private final MemoryMapper mapper;
    private final FeedRankingService feedRankingService;

    public MemoryService(
            MemoryRepository repository,
            UserRepository userRepository,
            TagRepository tagRepository,
            S3Service s3Service,
            MemoryMapper mapper,
            FeedRankingService feedRankingService
    ) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.tagRepository = tagRepository;
        this.s3Service = s3Service;
        this.mapper = mapper;
        this.feedRankingService = feedRankingService;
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
    public Page<UserMemoryResponse> getAllUserMemories(
            UUID userID,
            Pageable pageable
    ) {
        RequireOwner.requireOwner(userID);

        Set<UUID> favoriteIds = userRepository.findFavoriteIds(userID);

        return repository
                .findAllByUser_UuidOrderByCreatedAtDescUuidDesc(userID, pageable)
                .map(memory -> mapper.toDTOUserMemory(
                        memory,
                        userID,
                        favoriteIds.contains(memory.getUuid())
                ));
    }

    @Transactional(readOnly = true)
    public Page<MemoryResponseDTO> getAllUserProfileMemories(
            UUID id,
            UUID viewerID,
            Pageable pageable
    ) {
        RequireOwner.requireOwner(viewerID);

        if (!userRepository.existsById(id)) {
            throw new UserNotFoundException();
        }

        Set<UUID> favoriteIds = userRepository.findFavoriteIds(viewerID);

        return repository.findVisibleProfileMemories(
                id,
                viewerID,
                PrivacyTypes.PUBLIC,
                pageable
        ).map(memory -> mapper.toDTO(
                memory,
                viewerID,
                favoriteIds.contains(memory.getUuid())
        ));
    }

    @Transactional(readOnly = true)
    public Page<MemoryResponseDTO> getAllMemories(
            UUID viewerID,
            Pageable pageable
    ) {
        RequireOwner.requireOwner(viewerID);

        List<UUID> ranking = feedRankingService.getRanking(viewerID);

        long offset = pageable.getOffset();

        if (offset >= ranking.size()) {
            return new PageImpl<>(List.of(), pageable, ranking.size());
        }

        int start = (int) offset;
        int end = (int) Math.min(
                offset + pageable.getPageSize(),
                ranking.size()
        );

        List<UUID> pageIds = ranking.subList(start, end);

        Map<UUID, Memory> visibleMemories = repository.findVisibleRankedMemories(
                pageIds,
                viewerID,
                PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC
        ).stream().collect(Collectors.toMap(
                Memory::getUuid,
                Function.identity()
        ));

        Set<UUID> favoriteIds = userRepository.findFavoriteIds(viewerID);

        List<MemoryResponseDTO> content = pageIds.stream()
                .map(visibleMemories::get)
                .filter(Objects::nonNull)
                .map(memory -> mapper.toDTO(
                        memory,
                        viewerID,
                        favoriteIds.contains(memory.getUuid())
                ))
                .toList();

        return new PageImpl<>(content, pageable, ranking.size());
    }

    @Transactional(readOnly = true)
    public Page<MemoryResponseDTO> getAllFollowingMemories(
            UUID viewerID,
            Pageable pageable
    ) {
        RequireOwner.requireOwner(viewerID);

        Set<UUID> favoriteIds = userRepository.findFavoriteIds(viewerID);

        return repository
                .findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDescUuidDesc(
                        PrivacyTypes.PUBLIC,
                        viewerID,
                        pageable
                )
                .map(memory -> mapper.toDTO(
                        memory,
                        viewerID,
                        favoriteIds.contains(memory.getUuid())
                ));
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
    public Page<UserMemoryResponse> getAllUserFavoriteMemories(
            UUID userID,
            Pageable pageable
    ) {
        RequireOwner.requireOwner(userID);

        if (!userRepository.existsById(userID)) {
            throw new UserNotFoundException();
        }

        return repository.findVisibleFavoriteMemories(
                userID,
                PrivacyTypes.PUBLIC,
                pageable
        ).map(memory -> mapper.toDTOUserMemory(
                memory,
                userID,
                true
        ));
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
    public Page<UserMemoryResponse> getAllUserPinnedMemories(
            UUID userID,
            Pageable pageable
    ) {
        RequireOwner.requireOwner(userID);

        Set<UUID> favoriteIds = userRepository.findFavoriteIds(userID);

        return repository
                .findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(
                        userID,
                        pageable
                )
                .map(memory -> mapper.toDTOUserMemory(
                        memory,
                        userID,
                        favoriteIds.contains(memory.getUuid())
                ));
    }
}
