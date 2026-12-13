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
import com.memoriumm.repositories.MemoryRepository;
import com.memoriumm.repositories.TagRepository;
import com.memoriumm.repositories.UserRepository;
import com.memoriumm.utils.RequireOwner;
import jakarta.transaction.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.UUID;

@Service
public class TagService {

    private final TagRepository repository;
    private final UserRepository userRepository;
    private final TagMapper mapper;

    public TagService(TagRepository repository, UserRepository userRepository, TagMapper mapper) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.mapper = mapper;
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

        return mapper.toDTO(updatedTag);
    }

    public Set<TagResponseDTO> getAllUsersTags(UUID userID) {}

    public Set<TagResponseDTO> getAllCommunityTags() {}

    public Set<TagResponseDTO> getAllDefaultTags() {}

    public void deleteTag(UUID userID, int tagID) {}
}
