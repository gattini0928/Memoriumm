package com.memoriumm.controllers;

import com.memoriumm.dtos.CreateTagDTO;
import com.memoriumm.dtos.TagResponseDTO;
import com.memoriumm.dtos.UpdateTagDTO;
import com.memoriumm.services.TagService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/tags")
public class TagController {
    private static final int PAGE_SIZE = 10;
    private static Pageable fixedPage(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), PAGE_SIZE);
    }
    private final TagService service;

    public TagController(TagService service) {
        this.service = service;
    }

    @PostMapping("/register")
    public ResponseEntity<TagResponseDTO> registerTag(
            @Valid @RequestBody CreateTagDTO dto,
            @AuthenticationPrincipal Jwt jwt
    ){

        UUID userID = UUID.fromString(jwt.getSubject());

        TagResponseDTO newTag = service.register(
                userID,
                dto.name(),
                dto.icon(),
                dto.visibility()
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(newTag);

    }

    @PatchMapping("/update/{tagID}")
    public ResponseEntity<TagResponseDTO> updateTag(
            @Valid @RequestBody UpdateTagDTO dto,
            @PathVariable int tagID,
            @AuthenticationPrincipal Jwt jwt
    ){

        UUID userID = UUID.fromString(jwt.getSubject());

        TagResponseDTO tagResponseDTO = service.updateTag(
                userID,
                tagID,
                dto
        );

        return ResponseEntity.ok(tagResponseDTO);
    }

    @GetMapping("/user/all")
    public ResponseEntity<Page<TagResponseDTO>> allUserTags(
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ){
        UUID userID = UUID.fromString(jwt.getSubject());

        Page<TagResponseDTO> userTags = service.getAllUsersTags(userID, pageable);

        return ResponseEntity.ok(userTags);
    }

    @GetMapping("/all")
    public ResponseEntity<Page<TagResponseDTO>> allCommunityTags(
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ){
        UUID userID = UUID.fromString(jwt.getSubject());

        Page<TagResponseDTO> communityTags = service.getAllCommunityTags(userID, pageable);

        return ResponseEntity.ok(communityTags);
    }

    @GetMapping("/all/default")
    public ResponseEntity<Set<TagResponseDTO>> allDefaultTags(
            @AuthenticationPrincipal Jwt jwt
    ){
        UUID id = UUID.fromString(jwt.getSubject());

        Set<TagResponseDTO> defaultTags = service.getAllDefaultTags(id);

        return ResponseEntity.ok(defaultTags);
    }

    @DeleteMapping("/delete/{tagID}")
    public ResponseEntity<Void> deleteTag(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable int tagID
    ) {
        UUID userID = UUID.fromString(jwt.getSubject());

        service.deleteTag(userID, tagID);

        return ResponseEntity.noContent().build();
    }
}
