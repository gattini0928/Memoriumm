package com.memoriumm.controllers;

import com.memoriumm.config.SecurityConfig;
import com.memoriumm.dtos.*;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.exception.*;
import com.memoriumm.mappers.UserMapper;
import com.memoriumm.services.UserService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.Set;
import java.util.UUID;
import java.time.LocalDateTime;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.memoriumm.dtos.FollowRequestDTO;
import com.memoriumm.exception.FollowRequestNotFoundException;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import com.memoriumm.config.RateLimitTestConfig;
import org.springframework.context.annotation.Import;

@WebMvcTest(
        value = UserController.class,
        properties = "spring.data.web.pageable.serialization-mode=via-dto"
)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, RateLimitTestConfig.class})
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

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 20);
    private static final PageRequest SECOND_PAGE = PageRequest.of(1, 20);

    private static final String SIGNUP_URL = "/users/auth/signup";
    private static final String LOGIN_URL = "/users/auth/login";
    private static final String PROFILE_URL = "/users/me";
    private static final String PROFILE_BY_ID_URL = "/users/{id}";
    private static final String UPDATE_PASSWORD_URL = "/users/me/password";
    private static final String UPDATE_PROFILE_PICTURE_URL = "/users/me/profile-picture";
    private static final String FOLLOW_URL = "/users/{id}/follow";
    private static final String UNFOLLOW_URL = "/users/{id}/unfollow";
    private static final String FOLLOWERS_URL = "/users/{id}/followers";
    private static final String FOLLOWING_URL = "/users/{id}/following";
    private static final String FOLLOW_REQUESTS_URL = "/users/me/follow-requests";
    private static final String ACCEPT_FOLLOW_REQUEST_URL = "/users/me/follow-requests/{requestId}/accept";
    private static final String REJECT_FOLLOW_REQUEST_URL = "/users/me/follow-requests/{requestId}/reject";
    private static final String USER_SEARCH_URL = "/users/search";
    private static final String VERIFY_EMAIL_URL = "/users/auth/verify-email";
    private static final String RESEND_VERIFICATION_URL = "/users/auth/resend-verification";
    private static final String FORGOT_PASSWORD_URL = "/users/auth/forgot-password";
    private static final String RESET_PASSWORD_URL = "/users/auth/reset-password";
    private static final String REQUEST_ACCOUNT_DELETION_URL = "/users/me/deletion/request";
    private static final String CONFIRM_ACCOUNT_DELETION_URL = "/users/me/deletion/confirm";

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
                .uri(SIGNUP_URL)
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

    private static Stream<Arguments> invalidPayloads() {
        return Stream.of(
                Arguments.of(
                        "não pode estar vazio",
                        new CreateUserDTO("", "teste@gmail.com",
                                "gattini0928", "Password123#",
                                PrivacyTypes.PRIVATE)
                ),
                Arguments.of(
                        "E-mail inválido",
                        new CreateUserDTO("Gabriel Gattini", "testegmail.com",
                                "gattini0928", "Password123#",
                                PrivacyTypes.PRIVATE)
                ),
                Arguments.of(
                        "é obrigatório",
                        new CreateUserDTO("Gabriel Gattini", "teste@gmail.com",
                                "", "Password123#",
                                PrivacyTypes.PRIVATE)
                ),
                Arguments.of(
                        "entre 3 e 30 caracteres",
                        new CreateUserDTO("Gabriel Gattini", "teste@gmail.com",
                                "ga", "Password123#",
                                PrivacyTypes.PRIVATE)
                ),
                Arguments.of(
                        "não pode ser vazia",
                        new CreateUserDTO("Gabriel Gattini", "teste@gmail.com",
                                "gattini0928", "",
                                PrivacyTypes.PRIVATE)
                ),
                Arguments.of(
                        "no mínimo 8 caracteres",
                        new CreateUserDTO("Gabriel Gattini", "teste@gmail.com",
                                "gattini0928", "pass",
                                PrivacyTypes.PRIVATE)
                )
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidPayloads")
    void signupInvalidPayloadReturn400(
            String cases,
            CreateUserDTO dto
    ) {

        MvcTestResult result = mockMvc.post()
                .uri(SIGNUP_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    private static Stream<Arguments> invalidServicePayloads() {
        return Stream.of(
                Arguments.of(
                        "precisa conter apenas letras",
                        new CreateUserDTO("0928", "teste@gmail.com",
                                "gattini0928", "Password123#",
                                PrivacyTypes.PRIVATE),
                        InvalidNameException.class
                ),
                Arguments.of(
                        "nome e sobrenome",
                        new CreateUserDTO("Gabriel", "teste@gmail.com",
                                "gattini0928", "Password123#",
                                PrivacyTypes.PRIVATE),
                        InvalidNameException.class
                ),
                Arguments.of(
                        "ou sobrenome incompletos",
                        new CreateUserDTO("G Briel", "teste@gmail.com",
                                "gattini0928", "Password123#",
                                PrivacyTypes.PRIVATE),
                        InvalidNameException.class
                ),
                Arguments.of(
                        "sobrenome iguais",
                        new CreateUserDTO("Gabriel Gabriel", "teste@gmail.com",
                                "gattini0928", "Password123#",
                                PrivacyTypes.PRIVATE),
                        InvalidNameException.class
                ),
                Arguments.of(
                        "E-mail inválido",
                        new CreateUserDTO("Gabriel Gattini", "teste@gmailcom",
                                "gattini0928", "Password123#",
                                PrivacyTypes.PRIVATE),
                        InvalidEmailException.class
                ),
                Arguments.of(
                        "não pode conter @",
                        new CreateUserDTO("Gabriel Gattini", "teste@gmail.com",
                                "gattini@0928", "Password123#",
                                PrivacyTypes.PRIVATE),
                        InvalidUsernameException.class
                ),
                Arguments.of(
                        "letras, números, ponto ou underline",
                        new CreateUserDTO("Gabriel Gattini", "teste@gmail.com",
                                "gattini$", "Password123#",
                                PrivacyTypes.PRIVATE),
                        InvalidUsernameException.class
                ),
                Arguments.of(
                        "pelo menos uma letra maiúscula",
                        new CreateUserDTO("Gabriel Gattini", "teste@gmail.com",
                                "gattini0928", "password123#",
                                PrivacyTypes.PRIVATE),
                        InvalidCreatePasswordException.class
                ),
                Arguments.of(
                        "pelo menos um número",
                        new CreateUserDTO("Gabriel Gattini", "teste@gmail.com",
                                "gattini0928", "Password#",
                                PrivacyTypes.PRIVATE),
                        InvalidCreatePasswordException.class
                ),
                Arguments.of(
                        "pelo menos um caractere especial",
                        new CreateUserDTO("Gabriel Gattini", "teste@gmail.com",
                                "gattini0928", "Password0928",
                                PrivacyTypes.PRIVATE),
                        InvalidCreatePasswordException.class
                )
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidServicePayloads")
    void signupServiceExceptionReturn400(
            String cases,
            CreateUserDTO dto,
            Class<? extends RuntimeException> exceptionClass
    ) {

        RuntimeException exception = mock(exceptionClass);

        when(exception.getMessage()).thenReturn(cases);

        when(service.create(
                dto.name(),
                dto.email(),
                dto.username(),
                dto.password(),
                dto.privacy()
        )).thenThrow(exception);

        MvcTestResult result = mockMvc.post()
                .uri(SIGNUP_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST);

        verify(service).create(
                dto.name(),
                dto.email(),
                dto.username(),
                dto.password(),
                dto.privacy()
        );
    }

    private static Stream<Arguments> duplicateUserCases() {
        return Stream.of(
                Arguments.of(
                        "E-mail já cadastrado",
                        EmailAlreadyExistsException.class
                ),
                Arguments.of(
                        "Username já cadastrado",
                        UsernameAlreadyExistsException.class
                )
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("duplicateUserCases")
    void signupDuplicateUserReturn409(
            String cases,
            Class<? extends RuntimeException> exceptionClass
    ) {

        CreateUserDTO dto = new CreateUserDTO(
                "Gabriel Gattini",
                "teste@gmail.com",
                "gattini0928",
                "Password123#",
                PrivacyTypes.PRIVATE
        );

        when(service.create(
                dto.name(),
                dto.email(),
                dto.username(),
                dto.password(),
                dto.privacy()
        )).thenThrow(exceptionClass);

        MvcTestResult result = mockMvc.post()
                .uri(SIGNUP_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.CONFLICT);

        verify(service).create(
                dto.name(),
                dto.email(),
                dto.username(),
                dto.password(),
                dto.privacy()
        );
    }

    @Test
    void shouldLoginReturningTokenAndHTTPStatus200() {

        LoginRequestDTO dto = new LoginRequestDTO(
                "teste@gmail.com",
                "Password123#"
        );

        LoginResponseDTO response = new LoginResponseDTO(
                "fake-jwt-token",
                "Bearer"
        );

        when(service.login(
                dto.login(),
                dto.password()
        )).thenReturn(response);

        MvcTestResult result = mockMvc.post()
                .uri(LOGIN_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);

        assertThat(result).bodyJson()
                .extractingPath("$.accessToken")
                .isEqualTo("fake-jwt-token");

        assertThat(result).bodyJson()
                .extractingPath("$.tokenType")
                .isEqualTo("Bearer");

        verify(service).login(
                dto.login(),
                dto.password()
        );
    }

    private static Stream<Arguments> invalidLoginCases() {
        return Stream.of(
                Arguments.of(
                        "Usuário inexistente",
                        new LoginRequestDTO(
                                "inexistente@gmail.com",
                                "Password123#"
                        )
                ),
                Arguments.of(
                        "Senha incorreta",
                        new LoginRequestDTO(
                                "teste@gmail.com",
                                "WrongPassword123#"
                        )
                )
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidLoginCases")
    void shouldReturn401WhenCredentialsAreInvalid(
            String cases,
            LoginRequestDTO dto
    ) {

        when(service.login(
                dto.login(),
                dto.password()
        )).thenThrow(new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Credenciais inválidas"
        ));

        MvcTestResult result = mockMvc.post()
                .uri(LOGIN_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verify(service).login(
                dto.login(),
                dto.password()
        );
    }

    @Test
    void shouldReturnUserProfile() {

        UUID uuid = UUID.randomUUID();

        UserResponseDTO userResponseDTO = new UserResponseDTO(
                uuid,
                "Gabriel Gattini",
                "gattini0928",
                "",
                "",
                PrivacyTypes.PRIVATE,
                LocalDateTime.now(),
                0,
                0
        );

        when(service.findUserById(uuid))
                .thenReturn(userResponseDTO);

        MvcTestResult result = mockMvc.get()
                .uri(PROFILE_URL)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(uuid.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.name")
                .isEqualTo(userResponseDTO.name());

        assertThat(result).bodyJson()
                .extractingPath("$.username")
                .isEqualTo(userResponseDTO.username());

        verify(service).findUserById(uuid);

    }

    @Test
    void shouldReturnUserNotFoundExceptionInProfile() {

        UUID uuid = UUID.randomUUID();

        when(service.findUserById(uuid))
                .thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.get()
                .uri(PROFILE_URL)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(service).findUserById(uuid);
    }

    @Test
    void shouldReturnUnauthorizedAccessInProfile() {

        MvcTestResult result = mockMvc.get()
                .uri(PROFILE_URL)
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturnUserProfileByID() {

        UUID uuid = UUID.randomUUID();

        UserResponseDTO userResponseDTO = new UserResponseDTO(
                uuid,
                "Gabriel Gattini",
                "gattini0928",
                "",
                "",
                PrivacyTypes.PRIVATE,
                LocalDateTime.now(),
                0,
                0
        );

        when(service.findUserById(uuid))
                .thenReturn(userResponseDTO);

        MvcTestResult result = mockMvc.get()
                .uri(PROFILE_BY_ID_URL, uuid)
                .with(jwt())
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(uuid.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.name")
                .isEqualTo(userResponseDTO.name());

        assertThat(result).bodyJson()
                .extractingPath("$.username")
                .isEqualTo(userResponseDTO.username());

        verify(service).findUserById(uuid);

    }

    @Test
    void shouldUpdateProfile(){

        UUID uuid = UUID.randomUUID();

        UpdateProfileDTO updateProfileDTO = new UpdateProfileDTO(
                "Gabriel Gabriel",
                "teste@gmail.com",
                "gattini0928",
                "Backend Engineer",
                PrivacyTypes.PRIVATE

        );

        MvcTestResult result = mockMvc.patch()
                .uri(PROFILE_URL)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updateProfileDTO))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK);

        verify(service).updateProfile(uuid, updateProfileDTO);
    }

    @Test
    void shouldReturn400WhenUpdateProfilePayloadIsInvalid() {

        UUID uuid = UUID.randomUUID();

        UpdateProfileDTO updateProfileDTO = new UpdateProfileDTO(
                null,
                "email-invalido",
                null,
                null,
                null
        );

        doThrow(InvalidEmailException.class)
                .when(service).updateProfile(uuid, updateProfileDTO);

        MvcTestResult result = mockMvc.patch()
                .uri(PROFILE_URL)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updateProfileDTO))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST);

        verify(service).updateProfile(uuid, updateProfileDTO);
    }

    @Test
    void shouldReturn401WhenUpdateProfileIsUnauthenticated() {

        UpdateProfileDTO updateProfileDTO = new UpdateProfileDTO(
                null, null, null, "Backend Engineer", null
        );

        MvcTestResult result = mockMvc.patch()
                .uri(PROFILE_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updateProfileDTO))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn404WhenUpdateProfileUserNotFound() {

        UUID uuid = UUID.randomUUID();

        UpdateProfileDTO updateProfileDTO = new UpdateProfileDTO(
                null, null, null, "Backend Engineer", null
        );

        doThrow(UserNotFoundException.class)
                .when(service).updateProfile(uuid, updateProfileDTO);

        MvcTestResult result = mockMvc.patch()
                .uri(PROFILE_URL)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updateProfileDTO))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(service).updateProfile(uuid, updateProfileDTO);
    }

    private static Stream<Arguments> updateProfileConflictCases() {
        return Stream.of(
                Arguments.of(
                        "E-mail já cadastrado",
                        new UpdateProfileDTO(
                                null, "teste@gmail.com", null, null, null
                        ),
                        EmailAlreadyExistsException.class
                ),
                Arguments.of(
                        "Username já cadastrado",
                        new UpdateProfileDTO(
                                null, null, "gattini0928", null, null
                        ),
                        UsernameAlreadyExistsException.class
                )
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("updateProfileConflictCases")
    void shouldReturn409WhenUpdateProfileHasConflict(
            String cases,
            UpdateProfileDTO updateProfileDTO,
            Class<? extends RuntimeException> exceptionClass
    ) {

        UUID uuid = UUID.randomUUID();

        doThrow(exceptionClass)
                .when(service).updateProfile(uuid, updateProfileDTO);

        MvcTestResult result = mockMvc.patch()
                .uri(PROFILE_URL)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updateProfileDTO))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.CONFLICT);

        verify(service).updateProfile(uuid, updateProfileDTO);
    }

    @Test
    void shouldUpdatePassword() {

        UUID uuid = UUID.randomUUID();

        UpdatePasswordDTO updatePasswordDTO = new UpdatePasswordDTO(
                "Password123#",
                "NewPassword123#"
        );

        MvcTestResult result = mockMvc.put()
                .uri(UPDATE_PASSWORD_URL)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updatePasswordDTO))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NO_CONTENT);

        verify(service).updatePassword(
                uuid,
                updatePasswordDTO.currentPassword(),
                updatePasswordDTO.newPassword()
        );
    }

    @Test
    void shouldReturn400WhenCurrentPasswordIsInvalid() {

        UUID uuid = UUID.randomUUID();

        UpdatePasswordDTO dto = new UpdatePasswordDTO(
                "WrongPassword123#",
                "NewPassword123#"
        );

        doThrow(InvalidPasswordException.class)
                .when(service).updatePassword(
                        uuid,
                        dto.currentPassword(),
                        dto.newPassword()
                );

        MvcTestResult result = mockMvc.put()
                .uri(UPDATE_PASSWORD_URL)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST);

        verify(service).updatePassword(
                uuid,
                dto.currentPassword(),
                dto.newPassword()
        );
    }

    @Test
    void shouldReturn400WhenNewPasswordIsInvalid() {

        UUID uuid = UUID.randomUUID();

        UpdatePasswordDTO dto = new UpdatePasswordDTO(
                "Password123#",
                "123"
        );

        doThrow(InvalidCreatePasswordException.class)
                .when(service).updatePassword(
                        uuid,
                        dto.currentPassword(),
                        dto.newPassword()
                );

        MvcTestResult result = mockMvc.put()
                .uri(UPDATE_PASSWORD_URL)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST);

        verify(service).updatePassword(
                uuid,
                dto.currentPassword(),
                dto.newPassword()
        );
    }

    @Test
    void shouldReturn401WhenUpdatePasswordIsUnauthenticated() {

        UpdatePasswordDTO dto = new UpdatePasswordDTO(
                "Password123#",
                "NewPassword123#"
        );

        MvcTestResult result = mockMvc.put()
                .uri(UPDATE_PASSWORD_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn404WhenUpdatePasswordUserNotFound() {

        UUID uuid = UUID.randomUUID();

        UpdatePasswordDTO dto = new UpdatePasswordDTO(
                "Password123#",
                "NewPassword123#"
        );

        doThrow(UserNotFoundException.class)
                .when(service).updatePassword(
                        uuid,
                        dto.currentPassword(),
                        dto.newPassword()
                );

        MvcTestResult result = mockMvc.put()
                .uri(UPDATE_PASSWORD_URL)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(service).updatePassword(
                uuid,
                dto.currentPassword(),
                dto.newPassword()
        );
    }

    @Test
    void shouldUpdateProfilePicture() {

        UUID uuid = UUID.randomUUID();

        MockMultipartFile photo = new MockMultipartFile(
                "photo",
                "profile.png",
                MediaType.IMAGE_PNG_VALUE,
                new byte[]{1, 2, 3}
        );

        MvcTestResult result = mockMvc.put()
                .uri(UPDATE_PROFILE_PICTURE_URL)
                .multipart()
                .file(photo)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NO_CONTENT);

        verify(service).updateProfilePicture(
                eq(uuid),
                any(MultipartFile.class)
        );
    }

    @Test
    void shouldReturn400WhenPhotoIsMissing() {

        UUID uuid = UUID.randomUUID();

        MvcTestResult result = mockMvc.put()
                .uri(UPDATE_PROFILE_PICTURE_URL)
                .multipart()
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn401WhenUpdateProfilePictureIsUnauthenticated() {

        MockMultipartFile photo = new MockMultipartFile(
                "photo",
                "profile.png",
                MediaType.IMAGE_PNG_VALUE,
                new byte[]{1, 2, 3}
        );

        MvcTestResult result = mockMvc.put()
                .uri(UPDATE_PROFILE_PICTURE_URL)
                .multipart()
                .file(photo)
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn404WhenUpdateProfilePictureUserNotFound() {

        UUID uuid = UUID.randomUUID();

        MockMultipartFile photo = new MockMultipartFile(
                "photo",
                "profile.png",
                MediaType.IMAGE_PNG_VALUE,
                new byte[]{1, 2, 3}
        );

        doThrow(UserNotFoundException.class)
                .when(service).updateProfilePicture(
                        eq(uuid),
                        any(MultipartFile.class)
                );

        MvcTestResult result = mockMvc.put()
                .uri(UPDATE_PROFILE_PICTURE_URL)
                .multipart()
                .file(photo)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(service).updateProfilePicture(
                eq(uuid),
                any(MultipartFile.class)
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Imagem vazia",
            "Imagem maior que 5 MB",
            "Formato inválido"
    })
    void shouldReturn400WhenProfilePictureIsInvalid(String message) {

        UUID uuid = UUID.randomUUID();

        MockMultipartFile photo = new MockMultipartFile(
                "photo",
                "profile.png",
                MediaType.IMAGE_PNG_VALUE,
                new byte[]{1, 2, 3}
        );

        doThrow(new IllegalArgumentException(message))
                .when(service).updateProfilePicture(
                        eq(uuid),
                        any(MultipartFile.class)
                );

        MvcTestResult result = mockMvc.put()
                .uri(UPDATE_PROFILE_PICTURE_URL)
                .multipart()
                .file(photo)
                .with(jwt().jwt(token -> token.subject(uuid.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST);

        verify(service).updateProfilePicture(
                eq(uuid),
                any(MultipartFile.class)
        );
    }

    @Test
    void shouldFollowUser() {

        UUID followerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        MvcTestResult result = mockMvc.post()
                .uri(FOLLOW_URL, userId)
                .with(jwt().jwt(token -> token.subject(followerId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NO_CONTENT);

        verify(service).followUser(followerId, userId);
    }

    @Test
    void shouldRejectFollowHimself() {

        UUID followerId = UUID.randomUUID();

        doThrow(new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Você não pode seguir a si mesmo"
        )).when(service).followUser(followerId, followerId);

        MvcTestResult result = mockMvc.post()
                .uri(FOLLOW_URL, followerId)
                .with(jwt().jwt(token -> token.subject(followerId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST);

        verify(service).followUser(followerId, followerId);
    }

    @Test
    void shouldReturn401WhenFollowIsUnauthenticated() {

        UUID userId = UUID.randomUUID();

        MvcTestResult result = mockMvc.post()
                .uri(FOLLOW_URL, userId)
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn404WhenFollowUserNotFound() {

        UUID followerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        doThrow(UserNotFoundException.class)
                .when(service).followUser(followerId, userId);

        MvcTestResult result = mockMvc.post()
                .uri(FOLLOW_URL, userId)
                .with(jwt().jwt(token -> token.subject(followerId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(service).followUser(followerId, userId);
    }

    @Test
    void shouldUnfollowUser() {

        UUID followerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        MvcTestResult result = mockMvc.post()
                .uri(UNFOLLOW_URL, userId)
                .with(jwt().jwt(token -> token.subject(followerId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NO_CONTENT);

        verify(service).unfollowUser(followerId, userId);
    }

    @Test
    void shouldReturn401WhenUnfollowIsUnauthenticated() {

        UUID userId = UUID.randomUUID();

        MvcTestResult result = mockMvc.post()
                .uri(UNFOLLOW_URL, userId)
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn404WhenUnfollowUserNotFound() {

        UUID followerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        doThrow(UserNotFoundException.class)
                .when(service).unfollowUser(followerId, userId);

        MvcTestResult result = mockMvc.post()
                .uri(UNFOLLOW_URL, userId)
                .with(jwt().jwt(token -> token.subject(followerId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(service).unfollowUser(followerId, userId);
    }

    private void assertPageMetadata(
            MvcTestResult result,
            int number,
            int totalElements,
            int totalPages
    ) {
        assertThat(result).bodyJson()
                .extractingPath("$.page.number")
                .isEqualTo(number);

        assertThat(result).bodyJson()
                .extractingPath("$.page.size")
                .isEqualTo(20);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalElements")
                .isEqualTo(totalElements);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalPages")
                .isEqualTo(totalPages);
    }

    private UserResponseDTO createPageUserResponse() {
        return new UserResponseDTO(
                UUID.randomUUID(),
                "Maria Silva",
                "maria123",
                null,
                null,
                PrivacyTypes.PUBLIC,
                LocalDateTime.now(),
                0,
                0
        );
    }

    @Test
    void shouldReturnAllUserFollowers() {

        UUID userId = UUID.randomUUID();

        UserResponseDTO follower1 = new UserResponseDTO(
                UUID.randomUUID(),
                "Maria Silva",
                "mariasilva",
                null,
                null,
                PrivacyTypes.PUBLIC,
                LocalDateTime.now(),
                0,
                0
        );

        UserResponseDTO follower2 = new UserResponseDTO(
                UUID.randomUUID(),
                "João Silva",
                "joaosilva",
                null,
                null,
                PrivacyTypes.PUBLIC,
                LocalDateTime.now(),
                0,
                0
        );

        when(service.getAllUserFollowers(userId, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(follower2, follower1), FIRST_PAGE, 2));

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOWERS_URL, userId)
                .with(jwt())
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);

        assertPageMetadata(result, 0, 2, 1);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].username")
                .asArray()
                .containsExactly("joaosilva", "mariasilva");

        verify(service).getAllUserFollowers(userId, FIRST_PAGE);
    }

    @Test
    void shouldReturnEmptyFollowers() {

        UUID userId = UUID.randomUUID();

        when(service.getAllUserFollowers(userId, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOWERS_URL, userId)
                .with(jwt())
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content")
                .asArray()
                .isEmpty();

        assertPageMetadata(result, 0, 0, 0);

        verify(service).getAllUserFollowers(userId, FIRST_PAGE);
    }

    @Test
    void shouldReturn401WhenFollowersIsUnauthenticated() {

        UUID userId = UUID.randomUUID();

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOWERS_URL, userId)
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn404WhenFollowersUserNotFound() {

        UUID userId = UUID.randomUUID();

        when(service.getAllUserFollowers(userId, FIRST_PAGE))
                .thenThrow(UserNotFoundException.class);

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOWERS_URL, userId)
                .with(jwt())
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(service).getAllUserFollowers(userId, FIRST_PAGE);
    }

    @Test
    void shouldReturnAllUserFollowing() {

        UUID userId = UUID.randomUUID();

        UserResponseDTO following1 = new UserResponseDTO(
                UUID.randomUUID(),
                "Maria Silva",
                "mariasilva",
                null,
                null,
                PrivacyTypes.PUBLIC,
                LocalDateTime.now(),
                0,
                0
        );

        UserResponseDTO following2 = new UserResponseDTO(
                UUID.randomUUID(),
                "João Silva",
                "joaosilva",
                null,
                null,
                PrivacyTypes.PUBLIC,
                LocalDateTime.now(),
                0,
                0
        );

        when(service.getAllUserFollowing(userId, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(following2, following1), FIRST_PAGE, 2));

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOWING_URL, userId)
                .with(jwt())
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);

        assertPageMetadata(result, 0, 2, 1);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].username")
                .asArray()
                .containsExactly("joaosilva", "mariasilva");

        verify(service).getAllUserFollowing(userId, FIRST_PAGE);
    }

    @Test
    void shouldReturnEmptyFollowing() {

        UUID userId = UUID.randomUUID();

        when(service.getAllUserFollowing(userId, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOWING_URL, userId)
                .with(jwt())
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content")
                .asArray()
                .isEmpty();

        assertPageMetadata(result, 0, 0, 0);

        verify(service).getAllUserFollowing(userId, FIRST_PAGE);
    }

    @Test
    void shouldReturn401WhenFollowingIsUnauthenticated() {

        UUID userId = UUID.randomUUID();

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOWING_URL, userId)
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn404WhenFollowingUserNotFound() {

        UUID userId = UUID.randomUUID();

        when(service.getAllUserFollowing(userId, FIRST_PAGE))
                .thenThrow(UserNotFoundException.class);

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOWING_URL, userId)
                .with(jwt())
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(service).getAllUserFollowing(userId, FIRST_PAGE);
    }

    @Test
    void shouldReturnAllFollowRequests() {

        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        UserResponseDTO requester = new UserResponseDTO(
                UUID.randomUUID(),
                "Maria Silva",
                "mariasilva",
                null,
                null,
                PrivacyTypes.PUBLIC,
                LocalDateTime.now(),
                0,
                0
        );

        FollowRequestDTO request = new FollowRequestDTO(
                requestId,
                requester,
                LocalDateTime.now()
        );

        when(service.getAllFollowRequests(userId, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(request), FIRST_PAGE, 1));

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOW_REQUESTS_URL)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);

        assertPageMetadata(result, 0, 1, 1);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].uuid")
                .isEqualTo(requestId.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].requester.username")
                .isEqualTo("mariasilva");

        verify(service).getAllFollowRequests(userId, FIRST_PAGE);
    }

    @Test
    void shouldReturnEmptyFollowRequests() {

        UUID userId = UUID.randomUUID();

        when(service.getAllFollowRequests(userId, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOW_REQUESTS_URL)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content")
                .asArray()
                .isEmpty();

        assertPageMetadata(result, 0, 0, 0);

        verify(service).getAllFollowRequests(userId, FIRST_PAGE);
    }

    @Test
    void shouldReturn401WhenFollowRequestsIsUnauthenticated() {

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOW_REQUESTS_URL)
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldAcceptFollowRequest() {

        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        MvcTestResult result = mockMvc.post()
                .uri(ACCEPT_FOLLOW_REQUEST_URL, requestId)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NO_CONTENT);

        verify(service).acceptFollowRequest(userId, requestId);
    }

    @Test
    void shouldReturn401WhenAcceptFollowRequestIsUnauthenticated() {

        UUID requestId = UUID.randomUUID();

        MvcTestResult result = mockMvc.post()
                .uri(ACCEPT_FOLLOW_REQUEST_URL, requestId)
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn404WhenAcceptFollowRequestNotFound() {

        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        doThrow(FollowRequestNotFoundException.class)
                .when(service).acceptFollowRequest(userId, requestId);

        MvcTestResult result = mockMvc.post()
                .uri(ACCEPT_FOLLOW_REQUEST_URL, requestId)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(service).acceptFollowRequest(userId, requestId);
    }

    @Test
    void shouldReturn403WhenAcceptFollowRequestIsForbidden() {

        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        doThrow(new AccessDeniedException("Acesso negado"))
                .when(service).acceptFollowRequest(userId, requestId);

        MvcTestResult result = mockMvc.post()
                .uri(ACCEPT_FOLLOW_REQUEST_URL, requestId)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.FORBIDDEN);

        verify(service).acceptFollowRequest(userId, requestId);
    }

    @Test
    void shouldRejectFollowRequest() {

        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        MvcTestResult result = mockMvc.post()
                .uri(REJECT_FOLLOW_REQUEST_URL, requestId)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NO_CONTENT);

        verify(service).rejectFollowRequest(userId, requestId);
    }

    @Test
    void shouldReturn401WhenRejectFollowRequestIsUnauthenticated() {

        UUID requestId = UUID.randomUUID();

        MvcTestResult result = mockMvc.post()
                .uri(REJECT_FOLLOW_REQUEST_URL, requestId)
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn404WhenRejectFollowRequestNotFound() {

        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        doThrow(FollowRequestNotFoundException.class)
                .when(service).rejectFollowRequest(userId, requestId);

        MvcTestResult result = mockMvc.post()
                .uri(REJECT_FOLLOW_REQUEST_URL, requestId)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(service).rejectFollowRequest(userId, requestId);
    }

    @Test
    void shouldReturn403WhenRejectFollowRequestIsForbidden() {

        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        doThrow(new AccessDeniedException("Acesso negado"))
                .when(service).rejectFollowRequest(userId, requestId);

        MvcTestResult result = mockMvc.post()
                .uri(REJECT_FOLLOW_REQUEST_URL, requestId)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.FORBIDDEN);

        verify(service).rejectFollowRequest(userId, requestId);
    }

    @Test
    void shouldReturnFollowStatus() {

        UUID userID = UUID.randomUUID();
        UUID followingID = UUID.randomUUID();
        UUID requestedID = UUID.randomUUID();

        FollowStatusDTO dto = new FollowStatusDTO(
                Set.of(followingID),
                Set.of(requestedID)
        );

        when(service.getFollowStatus(userID))
                .thenReturn(dto);

        MvcTestResult result = mockMvc.get()
                .uri("/users/me/follow-status")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())
                ))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.following[0]")
                .isEqualTo(followingID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.requested[0]")
                .isEqualTo(requestedID.toString());

        verify(service).getFollowStatus(userID);
    }

    @Test
    void shouldReturn401WhenFollowStatusIsUnauthenticated() {

        MvcTestResult result = mockMvc.get()
                .uri("/users/me/follow-status")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturnUsersMatchingSearchQuery() {

        UUID userID = UUID.randomUUID();

        UserResponseDTO firstUser = new UserResponseDTO(
                UUID.randomUUID(),
                "Maria Silva",
                "maria123",
                null,
                null,
                PrivacyTypes.PUBLIC,
                LocalDateTime.now(),
                0,
                0
        );

        UserResponseDTO secondUser = new UserResponseDTO(
                UUID.randomUUID(),
                "Maria Souza",
                "maria456",
                null,
                null,
                PrivacyTypes.PRIVATE,
                LocalDateTime.now(),
                0,
                0
        );

        when(service.searchUsers(userID, "maria", FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(firstUser, secondUser), FIRST_PAGE, 2));

        MvcTestResult result = mockMvc.get()
                .uri(USER_SEARCH_URL)
                .param("query", "maria")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())
                ))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);

        assertPageMetadata(result, 0, 2, 1);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].uuid")
                .isEqualTo(firstUser.uuid().toString());

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].username")
                .isEqualTo(firstUser.username());

        assertThat(result).bodyJson()
                .extractingPath("$.content[1].uuid")
                .isEqualTo(secondUser.uuid().toString());

        assertThat(result).bodyJson()
                .extractingPath("$.content[1].username")
                .isEqualTo(secondUser.username());

        assertThat(result).bodyJson()
                .doesNotHavePath("$.content[0].email");

        assertThat(result).bodyJson()
                .doesNotHavePath("$.content[0].password");

        assertThat(result).bodyJson()
                .doesNotHavePath("$.content[1].email");

        assertThat(result).bodyJson()
                .doesNotHavePath("$.content[1].password");

        verify(service).searchUsers(userID, "maria", FIRST_PAGE);
    }

    @Test
    void shouldReturnEmptyPageWhenNoUsersMatchSearch() {

        UUID userID = UUID.randomUUID();

        when(service.searchUsers(userID, "inexistente", FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        MvcTestResult result = mockMvc.get()
                .uri(USER_SEARCH_URL)
                .param("query", "inexistente")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())
                ))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content")
                .asArray()
                .isEmpty();

        assertPageMetadata(result, 0, 0, 0);

        verify(service).searchUsers(userID, "inexistente", FIRST_PAGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "g", " "})
    void shouldReturnEmptyPageWhenSearchQueryIsInvalid(String query) {

        UUID userID = UUID.randomUUID();

        when(service.searchUsers(userID, query, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        MvcTestResult result = mockMvc.get()
                .uri(USER_SEARCH_URL)
                .param("query", query)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())
                ))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content")
                .asArray()
                .isEmpty();

        assertPageMetadata(result, 0, 0, 0);

        verify(service).searchUsers(userID, query, FIRST_PAGE);
    }

    @Test
    void shouldReturn400WhenSearchQueryParameterIsMissing() {

        UUID userID = UUID.randomUUID();

        MvcTestResult result = mockMvc.get()
                .uri(USER_SEARCH_URL)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())
                ))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn401WhenUserSearchIsUnauthenticated() {

        MvcTestResult result = mockMvc.get()
                .uri(USER_SEARCH_URL)
                .param("query", "gabriel")
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn404WhenSearchRequesterDoesNotExist() {

        UUID userID = UUID.randomUUID();

        when(service.searchUsers(userID, "gabriel", FIRST_PAGE))
                .thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.get()
                .uri(USER_SEARCH_URL)
                .param("query", "gabriel")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())
                ))
                .exchange();

        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND);

        verify(service).searchUsers(userID, "gabriel", FIRST_PAGE);
    }

    @Test
    void shouldReturnSecondFollowersPage() {
        UUID userId = UUID.randomUUID();
        UserResponseDTO expected = createPageUserResponse();

        when(service.getAllUserFollowers(userId, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), SECOND_PAGE, 21));

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOWERS_URL, userId)
                .param("page", "1")
                .param("size", "50")
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertPageMetadata(result, 1, 21, 2);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(expected.uuid().toString());

        verify(service).getAllUserFollowers(userId, SECOND_PAGE);
    }

    @Test
    void shouldReturnSecondFollowingPage() {
        UUID userId = UUID.randomUUID();
        UserResponseDTO expected = createPageUserResponse();

        when(service.getAllUserFollowing(userId, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), SECOND_PAGE, 21));

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOWING_URL, userId)
                .param("page", "1")
                .param("size", "50")
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertPageMetadata(result, 1, 21, 2);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(expected.uuid().toString());

        verify(service).getAllUserFollowing(userId, SECOND_PAGE);
    }

    @Test
    void shouldReturnSecondFollowRequestsPage() {
        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        FollowRequestDTO expected = new FollowRequestDTO(
                requestId, createPageUserResponse(), LocalDateTime.now()
        );

        when(service.getAllFollowRequests(userId, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), SECOND_PAGE, 21));

        MvcTestResult result = mockMvc.get()
                .uri(FOLLOW_REQUESTS_URL)
                .param("page", "1")
                .param("size", "50")
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertPageMetadata(result, 1, 21, 2);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(requestId.toString());

        verify(service).getAllFollowRequests(userId, SECOND_PAGE);
    }

    @Test
    void shouldReturnSecondUserSearchPage() {
        UUID userId = UUID.randomUUID();
        UserResponseDTO expected = createPageUserResponse();

        when(service.searchUsers(userId, "maria", SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), SECOND_PAGE, 21));

        MvcTestResult result = mockMvc.get()
                .uri(USER_SEARCH_URL)
                .param("query", "maria")
                .param("page", "1")
                .param("size", "50")
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertPageMetadata(result, 1, 21, 2);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(expected.uuid().toString());

        verify(service).searchUsers(userId, "maria", SECOND_PAGE);
    }

    @Test
    void shouldVerifyEmailReturning204WithoutAuthentication() {
        EmailTokenRequestDTO dto =
                new EmailTokenRequestDTO("verification-token");

        MvcTestResult result = mockMvc.post()
                .uri(VERIFY_EMAIL_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        verify(service).verifyEmail(dto.token());
    }

    @Test
    void shouldResendVerificationReturning204WithoutAuthentication() {
        EmailRequestDTO dto =
                new EmailRequestDTO("maria@example.com");

        MvcTestResult result = mockMvc.post()
                .uri(RESEND_VERIFICATION_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        verify(service).sendVerificationEmail(dto.email());
    }

    @Test
    void shouldRequestPasswordResetReturning204WithoutAuthentication() {
        EmailRequestDTO dto =
                new EmailRequestDTO("maria@example.com");

        MvcTestResult result = mockMvc.post()
                .uri(FORGOT_PASSWORD_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        verify(service).requestPasswordReset(dto.email());
    }

    @Test
    void shouldResetPasswordReturning204WithoutAuthentication() {
        ResetPasswordDTO dto = new ResetPasswordDTO(
                "password-reset-token", "NewPassword123#"
        );

        MvcTestResult result = mockMvc.post()
                .uri(RESET_PASSWORD_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        verify(service).resetPassword(dto.token(), dto.newPassword());
    }

    @Test
    void shouldRequestAccountDeletionReturning204() {
        UUID userId = UUID.randomUUID();

        DeleteAccountRequestDTO dto =
                new DeleteAccountRequestDTO("Password123#");

        MvcTestResult result = mockMvc.post()
                .uri(REQUEST_ACCOUNT_DELETION_URL)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        verify(service).requestAccountDeletion(userId, dto.currentPassword());
    }

    @Test
    void shouldConfirmAccountDeletionReturning204() {
        UUID userId = UUID.randomUUID();

        EmailTokenRequestDTO dto =
                new EmailTokenRequestDTO("account-deletion-token");

        MvcTestResult result = mockMvc.post()
                .uri(CONFIRM_ACCOUNT_DELETION_URL)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        verify(service).confirmAccountDeletion(userId, dto.token());
    }

    private static Stream<Arguments> invalidPublicEmailFlowPayloads() {
        String longToken = "t".repeat(129);
        String longEmail = "a@" + "b".repeat(60)
                + "." + "c".repeat(60)
                + "." + "d".repeat(26) + ".com";

        return Stream.of(
                Arguments.of(VERIFY_EMAIL_URL,
                        new EmailTokenRequestDTO(null)),
                Arguments.of(VERIFY_EMAIL_URL,
                        new EmailTokenRequestDTO(" ")),
                Arguments.of(VERIFY_EMAIL_URL,
                        new EmailTokenRequestDTO(longToken)),
                Arguments.of(RESEND_VERIFICATION_URL,
                        new EmailRequestDTO(null)),
                Arguments.of(RESEND_VERIFICATION_URL,
                        new EmailRequestDTO(" ")),
                Arguments.of(RESEND_VERIFICATION_URL,
                        new EmailRequestDTO("email-invalido")),
                Arguments.of(RESEND_VERIFICATION_URL,
                        new EmailRequestDTO(longEmail)),
                Arguments.of(FORGOT_PASSWORD_URL,
                        new EmailRequestDTO(null)),
                Arguments.of(FORGOT_PASSWORD_URL,
                        new EmailRequestDTO(" ")),
                Arguments.of(FORGOT_PASSWORD_URL,
                        new EmailRequestDTO("email-invalido")),
                Arguments.of(FORGOT_PASSWORD_URL,
                        new EmailRequestDTO(longEmail)),
                Arguments.of(RESET_PASSWORD_URL,
                        new ResetPasswordDTO(null, "NewPassword123#")),
                Arguments.of(RESET_PASSWORD_URL,
                        new ResetPasswordDTO(" ", "NewPassword123#")),
                Arguments.of(RESET_PASSWORD_URL,
                        new ResetPasswordDTO(longToken, "NewPassword123#")),
                Arguments.of(RESET_PASSWORD_URL,
                        new ResetPasswordDTO("password-reset-token", null)),
                Arguments.of(RESET_PASSWORD_URL,
                        new ResetPasswordDTO("password-reset-token", " "))
        );
    }

    @ParameterizedTest
    @MethodSource("invalidPublicEmailFlowPayloads")
    void shouldReturn400WhenPublicEmailFlowPayloadIsInvalid(
            String url, Object dto
    ) {
        MvcTestResult result = mockMvc.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(service);
    }

    private static Stream<Arguments> invalidAccountDeletionPayloads() {
        return Stream.of(
                Arguments.of(REQUEST_ACCOUNT_DELETION_URL,
                        new DeleteAccountRequestDTO(null)),
                Arguments.of(REQUEST_ACCOUNT_DELETION_URL,
                        new DeleteAccountRequestDTO(" ")),
                Arguments.of(CONFIRM_ACCOUNT_DELETION_URL,
                        new EmailTokenRequestDTO(null)),
                Arguments.of(CONFIRM_ACCOUNT_DELETION_URL,
                        new EmailTokenRequestDTO(" ")),
                Arguments.of(CONFIRM_ACCOUNT_DELETION_URL,
                        new EmailTokenRequestDTO("t".repeat(129)))
        );
    }

    @ParameterizedTest
    @MethodSource("invalidAccountDeletionPayloads")
    void shouldReturn400WhenAccountDeletionPayloadIsInvalid(
            String url, Object dto
    ) {
        UUID userId = UUID.randomUUID();

        MvcTestResult result = mockMvc.post()
                .uri(url)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(service);
    }

    private static Stream<Arguments> unauthenticatedAccountDeletionCases() {
        return Stream.of(
                Arguments.of(REQUEST_ACCOUNT_DELETION_URL,
                        new DeleteAccountRequestDTO("Password123#")),
                Arguments.of(CONFIRM_ACCOUNT_DELETION_URL,
                        new EmailTokenRequestDTO("account-deletion-token"))
        );
    }

    @ParameterizedTest
    @MethodSource("unauthenticatedAccountDeletionCases")
    void shouldReturn401WhenAccountDeletionIsUnauthenticated(
            String url, Object dto
    ) {
        MvcTestResult result = mockMvc.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        verifyNoInteractions(service);
    }

    @Test
    void shouldReturn403WhenLoginEmailIsNotVerified() {
        LoginRequestDTO dto = new LoginRequestDTO(
                "maria@example.com", "Password123#"
        );

        when(service.login(dto.login(), dto.password()))
                .thenThrow(new EmailNotVerifiedException());

        MvcTestResult result = mockMvc.post()
                .uri(LOGIN_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        verify(service).login(dto.login(), dto.password());
    }

    @Test
    void shouldReturn400WhenEmailVerificationTokenIsInvalid() {
        EmailTokenRequestDTO dto =
                new EmailTokenRequestDTO("invalid-token");

        doThrow(new InvalidEmailTokenException())
                .when(service).verifyEmail(dto.token());

        MvcTestResult result = mockMvc.post()
                .uri(VERIFY_EMAIL_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verify(service).verifyEmail(dto.token());
    }

    @Test
    void shouldReturn400WhenPasswordResetTokenIsInvalid() {
        ResetPasswordDTO dto = new ResetPasswordDTO(
                "invalid-token", "NewPassword123#"
        );

        doThrow(new InvalidEmailTokenException())
                .when(service).resetPassword(dto.token(), dto.newPassword());

        MvcTestResult result = mockMvc.post()
                .uri(RESET_PASSWORD_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verify(service).resetPassword(dto.token(), dto.newPassword());
    }

    @Test
    void shouldReturn400WhenResetPasswordIsRejectedByValidator() {
        ResetPasswordDTO dto =
                new ResetPasswordDTO("password-reset-token", "123");

        doThrow(new InvalidCreatePasswordException(
                "Sua senha deve conter no mínimo 8 caracteres"
        )).when(service).resetPassword(dto.token(), dto.newPassword());

        MvcTestResult result = mockMvc.post()
                .uri(RESET_PASSWORD_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verify(service).resetPassword(dto.token(), dto.newPassword());
    }

    @Test
    void shouldReturn400WhenAccountDeletionPasswordIsInvalid() {
        UUID userId = UUID.randomUUID();

        DeleteAccountRequestDTO dto =
                new DeleteAccountRequestDTO("WrongPassword123#");

        doThrow(InvalidPasswordException.class)
                .when(service).requestAccountDeletion(userId, dto.currentPassword());

        MvcTestResult result = mockMvc.post()
                .uri(REQUEST_ACCOUNT_DELETION_URL)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verify(service).requestAccountDeletion(userId, dto.currentPassword());
    }

    @Test
    void shouldReturn403WhenAccountDeletionEmailIsNotVerified() {
        UUID userId = UUID.randomUUID();

        DeleteAccountRequestDTO dto =
                new DeleteAccountRequestDTO("Password123#");

        doThrow(new EmailNotVerifiedException())
                .when(service).requestAccountDeletion(userId, dto.currentPassword());

        MvcTestResult result = mockMvc.post()
                .uri(REQUEST_ACCOUNT_DELETION_URL)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        verify(service).requestAccountDeletion(userId, dto.currentPassword());
    }

    @Test
    void shouldReturn404WhenAccountDeletionUserDoesNotExist() {
        UUID userId = UUID.randomUUID();

        DeleteAccountRequestDTO dto =
                new DeleteAccountRequestDTO("Password123#");

        doThrow(UserNotFoundException.class)
                .when(service).requestAccountDeletion(userId, dto.currentPassword());

        MvcTestResult result = mockMvc.post()
                .uri(REQUEST_ACCOUNT_DELETION_URL)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        verify(service).requestAccountDeletion(userId, dto.currentPassword());
    }

    @Test
    void shouldReturn400WhenAccountDeletionTokenIsInvalid() {
        UUID userId = UUID.randomUUID();

        EmailTokenRequestDTO dto =
                new EmailTokenRequestDTO("invalid-token");

        doThrow(new InvalidEmailTokenException())
                .when(service).confirmAccountDeletion(userId, dto.token());

        MvcTestResult result = mockMvc.post()
                .uri(CONFIRM_ACCOUNT_DELETION_URL)
                .with(jwt().jwt(token -> token.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verify(service).confirmAccountDeletion(userId, dto.token());
    }
}
