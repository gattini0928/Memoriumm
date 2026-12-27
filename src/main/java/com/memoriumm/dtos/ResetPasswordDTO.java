package com.memoriumm.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordDTO(

        @NotBlank(message = "O token é obrigatório")
        @Size(max = 128)
        String token,

        @NotBlank(message = "A nova senha é obrigatória")
        String newPassword

) {
}
