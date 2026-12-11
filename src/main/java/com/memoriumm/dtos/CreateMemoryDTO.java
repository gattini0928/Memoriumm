package com.memoriumm.dtos;

import com.memoriumm.enums.PrivacyTypes;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.multipart.MultipartFile;

import java.util.Set;

public record CreateMemoryDTO(

        @NotBlank(message = "O título é obrigatório")
        @Size(max = 100, message = "O título deve ter até 100 caracteres")
        String title,

        @NotNull(message = "Registre uma foto para essa memória")
        MultipartFile photo,

        @NotBlank(message = "A descrição é obrigatória")
        @Size(max = 1000, message = "A descrição deve ter até 1000 caracteres")
        String description,

        @NotNull(message = "Visibilidade obrigatória")
        PrivacyTypes visibility,

        Set<Integer> tagIds

) {
}