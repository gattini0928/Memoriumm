package com.memoriumm.dtos;

import com.memoriumm.enums.TagType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateTagDTO(
        @NotBlank(message = "O nome é obrigatório")
        @Size(max = 50, message = "O nome deve ter até 50 caracteres")
        String name,

        @Size(max = 50, message = "O icon deve ter até 50 caracteres de comprimento")
        String icon,

        @NotNull(message = "Visibilidade obrigatória")
        TagType visibility
) {
}
