package com.memoriumm.repositories;

import com.memoriumm.entities.Memory;
import com.memoriumm.enums.PrivacyTypes;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface MemoryRepository extends JpaRepository<Memory, UUID> {
    Set<Memory> findAllByUser_Uuid(UUID userID);
    List<Memory> findAllByVisibilityAndUser_PrivacyOrderByCreatedAtDesc(
            PrivacyTypes visibility,
            PrivacyTypes privacy
    );
}
