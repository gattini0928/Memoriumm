package com.memoriumm.dtos;

import jakarta.validation.constraints.NotBlank;

public record DeleteAccountRequestDTO(

        @NotBlank(message = "A senha atual é obrigatória")
        String currentPassword

) {
}