package com.memoriumm.controllers;

import com.memoriumm.dtos.CreateMemoryDTO;
import com.memoriumm.dtos.MemoryResponseDTO;
import com.memoriumm.services.MemoryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/memories")
public class MemoryController {

    private final MemoryService service;

    public MemoryController(MemoryService service) {
        this.service = service;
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
}