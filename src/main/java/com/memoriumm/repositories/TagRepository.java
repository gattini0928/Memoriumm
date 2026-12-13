package com.memoriumm.repositories;

import com.memoriumm.entities.Tag;
import com.memoriumm.enums.TagType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Set;
import java.util.UUID;

public interface TagRepository extends JpaRepository<Tag, Integer> {
    Set<Tag> findAllByCreatedBy_Uuid(UUID userID);

    Set<Tag> findAllByVisibility(TagType visibility);

    boolean existsByCreatedBy_UuidAndName(
            UUID userID,
            String name
    );
}