package com.memoriumm.repositories;

import com.memoriumm.entities.Tag;
import com.memoriumm.enums.TagType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Set;
import java.util.UUID;

public interface TagRepository extends JpaRepository<Tag, Integer> {
    Page<Tag> findAllByCreatedBy_UuidOrderByIdAsc(
            UUID userID,
            Pageable pageable
    );
    Page<Tag> findAllByVisibilityOrderByIdAsc(
            TagType visibility,
            Pageable pageable
    );

    Set<Tag> findAllByVisibility(TagType visibility);
    boolean existsByCreatedBy_UuidAndName(
            UUID userID,
            String name
    );
}