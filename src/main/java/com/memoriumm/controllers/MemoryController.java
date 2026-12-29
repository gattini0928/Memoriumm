package com.memoriumm.controllers;

import com.memoriumm.dtos.*;
import com.memoriumm.services.MemoryService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/memories")
public class MemoryController {

    private static final int PAGE_SIZE = 10;

    private final MemoryService service;

    public MemoryController(MemoryService service) {
        this.service = service;
    }

    private static Pageable fixedPage(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), PAGE_SIZE);
    }

    @PostMapping(
            value = "/publish",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<MemoryResponseDTO> publish(
            @Valid @ModelAttribute CreateMemoryDTO dto,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID id = UUID.fromString(jwt.getSubject());

        MemoryResponseDTO memoryResponseDTO = service.publish(
                id,
                dto.title(),
                dto.photo(),
                dto.description(),
                dto.visibility(),
                dto.tagIds()
        );

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(memoryResponseDTO);
    }

    @GetMapping("/{memoryID}")
    public ResponseEntity<MemoryResponseDTO> memory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID
    ) {
        UUID viewerID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        MemoryResponseDTO memoryResponseDTO =
                service.findMemoryByID(memoryID, viewerID);

        return ResponseEntity.ok(memoryResponseDTO);
    }

    @GetMapping("/me")
    public ResponseEntity<Page<UserMemoryResponse>> userMemories(
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        Page<UserMemoryResponse> memories =
                service.getAllUserMemories(userID, fixedPage(pageable));

        return ResponseEntity.ok(memories);
    }

    @GetMapping("/user/{userID}")
    public ResponseEntity<Page<MemoryResponseDTO>> userProfileMemories(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID userID,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ) {
        UUID viewerID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        Page<MemoryResponseDTO> memories =
                service.getAllUserProfileMemories(userID, viewerID, fixedPage(pageable));

        return ResponseEntity.ok(memories);
    }

    @GetMapping("/for-you")
    public ResponseEntity<Page<MemoryResponseDTO>> allMemories(
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ) {
        UUID viewerID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        Page<MemoryResponseDTO> memories =
                service.getAllMemories(viewerID, fixedPage(pageable));

        return ResponseEntity.ok(memories);
    }

    @GetMapping("/following")
    public ResponseEntity<Page<MemoryResponseDTO>> allFollowingMemories(
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ) {
        UUID viewerID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        Page<MemoryResponseDTO> memories =
                service.getAllFollowingMemories(viewerID, fixedPage(pageable));

        return ResponseEntity.ok(memories);
    }

    @GetMapping("/me/favorites")
    public ResponseEntity<Page<UserMemoryResponse>> allUserFavoriteMemories(
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ) {
        UUID viewerID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        Page<UserMemoryResponse> memories =
                service.getAllUserFavoriteMemories(viewerID, fixedPage(pageable));

        return ResponseEntity.ok(memories);
    }

    @GetMapping("/me/pinned")
    public ResponseEntity<Page<UserMemoryResponse>> allUserPinnedMemories(
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ) {
        UUID viewerID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        Page<UserMemoryResponse> memories =
                service.getAllUserPinnedMemories(viewerID, fixedPage(pageable));

        return ResponseEntity.ok(memories);
    }

    @PatchMapping(
            value = "/me/{memoryID}",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<UserMemoryResponse> updateMemory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID,
            @Valid @ModelAttribute UpdateMemoryDTO dto
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        UserMemoryResponse memoryResponse =
                service.updateMemory(userID, memoryID, dto);

        return ResponseEntity.ok(memoryResponse);
    }

    @DeleteMapping("/me/{memoryID}")
    public ResponseEntity<Void> deleteMemory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        service.deleteMemory(userID, memoryID);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/like/{memoryID}")
    public ResponseEntity<MemoryResponseDTO> likeMemory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        MemoryResponseDTO memoryResponseDTO = service.likeMemory(userID, memoryID);

        return ResponseEntity.ok(memoryResponseDTO);
    }

    @PostMapping("/unlike/{memoryID}")
    public ResponseEntity<MemoryResponseDTO> unlikeMemory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        MemoryResponseDTO memoryResponseDTO = service.unlikeMemory(userID, memoryID);

        return ResponseEntity.ok(memoryResponseDTO);
    }

    @PostMapping("/autumn-hype/{memoryID}")
    public ResponseEntity<MemoryResponseDTO> autumnHypeMemory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        MemoryResponseDTO memoryResponseDTO = service.autumnHypeMemory(userID, memoryID);

        return ResponseEntity.ok(memoryResponseDTO);
    }

    @PostMapping("/undo-hype/{memoryID}")
    public ResponseEntity<MemoryResponseDTO> undoAutumnHypeMemory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        MemoryResponseDTO memoryResponseDTO = service.undoAutumnHypeMemory(userID, memoryID);

        return ResponseEntity.ok(memoryResponseDTO);
    }

    @PostMapping("/favorite/{memoryID}")
    public ResponseEntity<UserMemoryResponse> favoriteMemory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        UserMemoryResponse memoryResponseDTO = service.favoriteMemory(userID, memoryID);

        return ResponseEntity.ok(memoryResponseDTO);
    }

    @PostMapping("/unfavorite/{memoryID}")
    public ResponseEntity<UserMemoryResponse> unfavoriteMemory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        UserMemoryResponse memoryResponseDTO = service.unfavoriteMemory(userID, memoryID);

        return ResponseEntity.ok(memoryResponseDTO);
    }

    @PostMapping("/pin/{memoryID}")
    public ResponseEntity<UserMemoryResponse> pinMemory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        UserMemoryResponse memoryResponseDTO = service.pinMemory(userID, memoryID);

        return ResponseEntity.ok(memoryResponseDTO);
    }

    @PostMapping("/unpin/{memoryID}")
    public ResponseEntity<UserMemoryResponse> unPinMemory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        UserMemoryResponse memoryResponseDTO = service.unpinMemory(userID, memoryID);

        return ResponseEntity.ok(memoryResponseDTO);
    }
}
