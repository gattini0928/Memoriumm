package com.memoriumm.controllers;

import com.memoriumm.dtos.CommentResponseDTO;
import com.memoriumm.dtos.CreateCommentDTO;
import com.memoriumm.dtos.UpdateCommentDTO;
import com.memoriumm.services.CommentService;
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

import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/comments")
public class CommentController {

    private static final int PAGE_SIZE = 10;
    private static Pageable fixedPage(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), PAGE_SIZE);
    }
    private final CommentService service;

    public CommentController(CommentService service) {
        this.service = service;
    }

    @PostMapping("/publish/{memoryID}")
    public ResponseEntity<CommentResponseDTO> publish(
            @Valid @RequestBody CreateCommentDTO dto,
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        CommentResponseDTO comment = service.publish(
                userID,
                memoryID,
                dto.text()
        );

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(comment);
    }

    @PatchMapping("/update/{commentID}")
    public ResponseEntity<CommentResponseDTO> updateComment(
            @Valid @RequestBody UpdateCommentDTO dto,
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID commentID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        CommentResponseDTO comment = service.updateComment(
                userID,
                commentID,
                dto
        );

        return ResponseEntity.ok(comment);
    }

    @GetMapping("/memory/{memoryID}")
    public ResponseEntity<Page<CommentResponseDTO>> allMemoryComments(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID memoryID,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        Page<CommentResponseDTO> comments =
                service.getAllMemoryComments(userID, memoryID, pageable);

        return ResponseEntity.ok(comments);
    }

    @DeleteMapping("/delete/{commentID}")
    public ResponseEntity<Void> deleteComment(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID commentID
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        service.deleteComment(userID, commentID);

        return ResponseEntity.noContent().build();
    }
}