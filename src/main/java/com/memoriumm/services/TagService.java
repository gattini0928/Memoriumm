package com.memoriumm.services;

import com.memoriumm.dtos.TagResponseDTO;
import com.memoriumm.dtos.UpdateTagDTO;
import com.memoriumm.entities.Tag;
import com.memoriumm.entities.User;
import com.memoriumm.enums.TagType;
import com.memoriumm.exception.TagAlreadyExistsException;
import com.memoriumm.exception.TagNotFoundException;
import com.memoriumm.exception.UserNotFoundException;
import com.memoriumm.mappers.TagMapper;
import com.memoriumm.repositories.TagRepository;
import com.memoriumm.repositories.UserRepository;
import com.memoriumm.utils.RequireOwner;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageImpl;
import tools.jackson.core.type.TypeReference;
import java.time.Duration;
import java.util.List;

@Service
public class TagService {

    private final TagRepository repository;
    private final UserRepository userRepository;
    private final TagMapper mapper;
    private final QueryCacheService queryCacheService;

    private static final String COMMUNITY_CACHE = "community-tags";

    @Value("${app.query-cache.ttl.default-tags}")
    private Duration defaultTagsCacheTtl;

    @Value("${app.query-cache.ttl.community-tags}")
    private Duration communityTagsCacheTtl;

    public TagService(TagRepository repository,
                      UserRepository userRepository,
                      TagMapper mapper,
                      QueryCacheService queryCacheService) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.mapper = mapper;
        this.queryCacheService = queryCacheService;
    }

    private void invalidateCommunityCache() {
        queryCacheService.invalidateAfterCommit(
                COMMUNITY_CACHE + ":version"
        );
    }

    @Transactional
    public TagResponseDTO register(
            UUID userID,
            String name,
            String icon,
            TagType visibility
    ) {
        RequireOwner.requireOwner(userID);

        User user = userRepository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        if (name == null || name.isBlank() || name.length() > 50) {
            throw new IllegalArgumentException("Nome da tag inválido");
        }

        if (icon != null && icon.length() > 50) {
            throw new IllegalArgumentException("Ícone inválido");
        }

        if (visibility == null || visibility == TagType.DEFAULT) {
            throw new IllegalArgumentException("Visibilidade inválida");
        }

        if (repository.existsByCreatedBy_UuidAndName(userID, name)) {
            throw new TagAlreadyExistsException(name);
        }

        Tag tag = new Tag();
        tag.setCreatedBy(user);
        tag.setName(name);
        tag.setIcon(icon);
        tag.setVisibility(visibility);

        Tag newTag = repository.save(tag);

        if (visibility == TagType.COMMUNITY) {
            invalidateCommunityCache();
        }

        return mapper.toDTO(newTag);
    }

    @Transactional
    public TagResponseDTO updateTag(
            UUID userID,
            int tagID,
            UpdateTagDTO dto
    ) {

        RequireOwner.requireOwner(userID);

        Tag tag = repository.findById(tagID)
                .orElseThrow(TagNotFoundException::new);

        boolean wasCommunity = tag.getVisibility() == TagType.COMMUNITY;

        if (tag.getVisibility() == TagType.DEFAULT) {
            throw new AccessDeniedException("Tags padrão não podem ser alteradas");
        }

        RequireOwner.requireOwner(tag.getCreatedBy().getUuid());

        if (dto.name() != null && !dto.name().equals(tag.getName())) {

            if (dto.name().isBlank() || dto.name().length() > 50) {
                throw new IllegalArgumentException("Nome da tag inválido");
            }

            if (repository.existsByCreatedBy_UuidAndName(userID, dto.name())) {
                throw new TagAlreadyExistsException(dto.name());
            }

            tag.setName(dto.name());
        }

        if (dto.icon() != null) {

            if (dto.icon().length() > 50) {
                throw new IllegalArgumentException("Ícone inválido");
            }

            tag.setIcon(dto.icon());
        }

        if (dto.visibility() != null) {

            if (dto.visibility() == TagType.DEFAULT) {
                throw new IllegalArgumentException("Visibilidade inválida");
            }

            tag.setVisibility(dto.visibility());
        }

        Tag updatedTag = repository.save(tag);

        if (wasCommunity || updatedTag.getVisibility() == TagType.COMMUNITY) {
            invalidateCommunityCache();
        }

        return mapper.toDTO(updatedTag);
    }

    @Transactional(readOnly = true)
    public Page<TagResponseDTO> getAllUsersTags(
            UUID userID,
            Pageable pageable
    ) {
        RequireOwner.requireOwner(userID);

        return repository
                .findAllByCreatedBy_UuidOrderByIdAsc(userID, pageable)
                .map(mapper::toDTO);
    }

    @Transactional(readOnly = true)
    public Page<TagResponseDTO> getAllCommunityTags(
            UUID userID,
            Pageable pageable
    ) {
        RequireOwner.requireOwner(userID);

        String version = queryCacheService.getVersion(
                COMMUNITY_CACHE,
                communityTagsCacheTtl
        );

        String cacheKey = COMMUNITY_CACHE + ":"
                + version + ":"
                + pageable.getPageNumber() + ":"
                + pageable.getPageSize() + ":"
                + pageable.getSort();

        CachedCommunityTags cached = queryCacheService.getOrLoad(
                cacheKey,
                new TypeReference<CachedCommunityTags>() {},
                communityTagsCacheTtl,
                () -> {
                    Page<Tag> result = repository
                            .findAllByVisibilityOrderByIdAsc(
                                    TagType.COMMUNITY,
                                    pageable
                            );

                    return new CachedCommunityTags(
                            result.getContent().stream()
                                    .map(Tag::getId)
                                    .toList(),
                            result.getTotalElements()
                    );
                }
        );

        if (cached.tagIds().isEmpty()) {
            return new PageImpl<>(
                    List.of(),
                    pageable,
                    cached.totalElements()
            );
        }

        List<TagResponseDTO> content = repository
                .findAllById(cached.tagIds())
                .stream()
                .filter(tag -> tag.getVisibility() == TagType.COMMUNITY)
                .sorted(java.util.Comparator.comparing(Tag::getId))
                .map(mapper::toDTO)
                .toList();

        return new PageImpl<>(
                content,
                pageable,
                cached.totalElements()
        );
    }

    private record CachedCommunityTags(
            List<Integer> tagIds,
            long totalElements
    ) {}

    @Transactional(readOnly = true)
    public Set<TagResponseDTO> getAllDefaultTags(UUID userID) {
        RequireOwner.requireOwner(userID);

        return queryCacheService.getOrLoad(
                "default-tags",
                new TypeReference<Set<TagResponseDTO>>() {},
                defaultTagsCacheTtl,
                () -> {
                    Set<TagResponseDTO> tagsDTOS = new HashSet<>();

                    for (Tag tag : repository.findAllByVisibility(TagType.DEFAULT)) {
                        tagsDTOS.add(mapper.toDTO(tag));
                    }

                    return tagsDTOS;
                }
        );
    }

    @Transactional
    public void deleteTag(UUID userID, int tagID) {
        RequireOwner.requireOwner(userID);

        Tag tag = repository.findById(tagID)
                        .orElseThrow(TagNotFoundException::new);

        if (tag.getVisibility() == TagType.DEFAULT) {
            throw new AccessDeniedException(
                    "Tags padrão não podem ser excluídas"
            );
        }

        RequireOwner.requireOwner(tag.getCreatedBy().getUuid());

        repository.delete(tag);

        if (tag.getVisibility() == TagType.COMMUNITY) {
            invalidateCommunityCache();
        }
    }
}
