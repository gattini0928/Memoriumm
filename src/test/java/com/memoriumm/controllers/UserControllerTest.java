package com.memoriumm.controllers;

import com.memoriumm.config.SecurityConfig;
import com.memoriumm.dtos.CreateUserDTO;
import com.memoriumm.dtos.UserResponseDTO;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.exception.GlobalExceptionHandler;
import com.memoriumm.mappers.UserMapper;
import com.memoriumm.services.UserService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import tools.jackson.databind.ObjectMapper;

import java.util.UUID;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class UserControllerTest {

    @Autowired
    MockMvcTester mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @MockitoBean
    UserMapper mapper;

    @MockitoBean
    UserService service;

    @MockitoBean
    JwtDecoder jwtDecoder;

    private static final String URL = "/users/auth/signup";

    @Test
    void shouldSignUpReturningJsonAndCreatedHTTPStatus() {

        UUID uuid = UUID.randomUUID();

        CreateUserDTO createUserDTO = new CreateUserDTO(
                "Gabriel Gattini",
                "teste@gmail.com",
                "gattini0928",
                "Password0928*",
                PrivacyTypes.PRIVATE
        );

        UserResponseDTO userResponseDTO = new UserResponseDTO(
                uuid,
                createUserDTO.name(),
                createUserDTO.username(),
                null,
                null,
                PrivacyTypes.PRIVATE,
                LocalDateTime.now(),
                0,
                0
        );

        when(service.create(
                createUserDTO.name(),
                createUserDTO.email(),
                createUserDTO.username(),
                createUserDTO.password(),
                createUserDTO.privacy()
        )).thenReturn(userResponseDTO);

        MvcTestResult result = mockMvc.post()
                .uri(URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(createUserDTO))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.CREATED)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(uuid.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.name")
                .isEqualTo(createUserDTO.name());

        assertThat(result).bodyJson()
                .extractingPath("$.username")
                .isEqualTo(createUserDTO.username());

        assertThat(result).bodyJson()
                .extractingPath("$.privacy")
                .isEqualTo("PRIVATE");

        assertThat(result).bodyJson()
                .doesNotHavePath("$.email");

        assertThat(result).bodyJson()
                .doesNotHavePath("$.password");

        verify(service).create(
                createUserDTO.name(),
                createUserDTO.email(),
                createUserDTO.username(),
                createUserDTO.password(),
                createUserDTO.privacy()
        );
    }
}