package com.memoriumm.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateCommentDTO(
        @NotBlank
        @Size(max = 500, message = "O comentário deve ter até 500 caracteres")
        String text
) {
}
