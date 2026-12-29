package com.memoriumm.integration;

import com.memoriumm.dtos.LoginRequestDTO;
import com.memoriumm.dtos.UpdatePasswordDTO;
import com.memoriumm.dtos.UpdateProfileDTO;
import com.memoriumm.entities.User;
import com.memoriumm.entities.FollowRequest;
import com.memoriumm.repositories.UserRepository;
import com.memoriumm.services.EmailService;
import com.memoriumm.services.S3Service;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

import com.memoriumm.dtos.CreateUserDTO;
import com.memoriumm.enums.PrivacyTypes;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.web.multipart.MultipartFile;

import com.memoriumm.repositories.FollowRequestRepository;
import jakarta.persistence.EntityManager;

import static org.mockito.Mockito.*;

@SpringBootTest(properties = "app.frontend-url=http://localhost:5173")
@AutoConfigureMockMvc
@Testcontainers
@Transactional
class UserIntegrationTest {

   private static final int USER_PAGE_SIZE = 20;

   @Container
   @ServiceConnection
   static PostgreSQLContainer postgres =
           new PostgreSQLContainer("postgres:16");

   @Autowired
   private MockMvcTester mockMvc;

   @Autowired
   private ObjectMapper objectMapper;

   @Autowired
   private UserRepository repository;

   @Autowired
   private FollowRequestRepository followRequestRepository;

   @Autowired
   private EntityManager entityManager;

   @MockitoBean
   private S3Service s3Service;

   @MockitoBean
   private EmailService emailService;

   @Test
   void contextLoads() {
   }

   private record FollowScenario(
           UUID requesterId,
           UUID recipientId,
           String requesterToken,
           String recipientToken
   ) {
   }

   private FollowScenario createFollowScenario() throws Exception {

      CreateUserDTO requesterDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      CreateUserDTO recipientDTO = new CreateUserDTO(
              "João Silva",
              "joao@gmail.com",
              "joaosilva",
              "Password123#",
              PrivacyTypes.PRIVATE
      );

      String requesterToken = createUserAndGetToken(requesterDTO);
      String recipientToken = createUserAndGetToken(recipientDTO);

      User requester = repository.findByEmailOrUsername(
              requesterDTO.email(),
              requesterDTO.username()
      ).orElseThrow();

      User recipient = repository.findByEmailOrUsername(
              recipientDTO.email(),
              recipientDTO.username()
      ).orElseThrow();

      return new FollowScenario(
              requester.getUuid(),
              recipient.getUuid(),
              requesterToken,
              recipientToken
      );
   }

   private UUID sendFollowRequest(FollowScenario scenario) {

      MvcTestResult result = mockMvc.post()
              .uri("/users/{id}/follow", scenario.recipientId())
              .header("Authorization",
                      "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.NO_CONTENT);

      entityManager.flush();
      entityManager.clear();

      return followRequestRepository
              .findAllByRecipient_UuidOrderByCreatedAtDescUuidDesc(
                      scenario.recipientId(), Pageable.unpaged()
              ).getContent()
              .getFirst()
              .getUuid();
   }

   @Test
   void shouldSignUpAndPersistUser() {

      CreateUserDTO dto = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      MvcTestResult result = mockMvc.post()
              .uri("/users/auth/signup")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(dto))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.CREATED);

      assertThat(result).bodyJson()
              .extractingPath("$.username")
              .isEqualTo(dto.username());

      assertThat(repository.existsByEmail(dto.email()))
              .isTrue();

      assertThat(repository.existsByUsername(dto.username()))
              .isTrue();

      entityManager.flush();
      entityManager.clear();

      User savedUser = repository.findByEmailOrUsername(
              dto.email(),
              dto.username()
      ).orElseThrow();

      assertThat(savedUser.isEmailVerified()).isFalse();
   }

   @Test
   void shouldRejectEmailAlreadyExists() {

      User user = new User();
      user.setName("Maria Silva");
      user.setEmail("maria@gmail.com");
      user.setUsername("mariaoriginal");
      user.setPassword("Password123#");
      user.setPrivacy(PrivacyTypes.PUBLIC);

      repository.saveAndFlush(user);

      CreateUserDTO dto = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      MvcTestResult result = mockMvc.post()
              .uri("/users/auth/signup")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(dto))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.CONFLICT);

      assertThat(result).bodyJson()
              .extractingPath("$.message")
              .isEqualTo("Este e-mail já está cadastrado");

      assertThat(repository.existsByUsername(dto.username()))
              .isFalse();
   }

   @Test
   void shouldRejectInvalidPayload() {

      CreateUserDTO dto = new CreateUserDTO(
              "",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PRIVATE
      );

      MvcTestResult result = mockMvc.post()
              .uri("/users/auth/signup")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(dto))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.BAD_REQUEST);

      assertThat(result).bodyJson()
              .extractingPath("$.message")
              .isEqualTo("O nome é obrigatório");

      assertThat(repository.existsByUsername(dto.username()))
              .isFalse();
   }

   @Test
   void shouldLoginSuccessfully() {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      MvcTestResult signupResult = mockMvc.post()
              .uri("/users/auth/signup")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(userDTO))
              .exchange();

      assertThat(signupResult)
              .hasStatus(HttpStatus.CREATED);

      markEmailVerified(userDTO);

      LoginRequestDTO loginDTO = new LoginRequestDTO(
              userDTO.email(),
              userDTO.password()
      );

      MvcTestResult result = mockMvc.post()
              .uri("/users/auth/login")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(loginDTO))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.OK);

      assertThat(result).bodyJson()
              .extractingPath("$.accessToken")
              .asString()
              .isNotBlank();

      assertThat(result).bodyJson()
              .extractingPath("$.tokenType")
              .isEqualTo("Bearer");
   }

   @Test
   void shouldRejectLoginWhenUserDoesNotExist() {

      LoginRequestDTO loginDTO = new LoginRequestDTO(
              "teste@hotmail.com",
              "Password!@3"
      );

      MvcTestResult result = mockMvc.post()
              .uri("/users/auth/login")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(loginDTO))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.UNAUTHORIZED);
   }

   @Test
   void shouldRejectLoginWhenPasswordIsInvalid() {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      MvcTestResult signupResult = mockMvc.post()
              .uri("/users/auth/signup")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(userDTO))
              .exchange();

      assertThat(signupResult)
              .hasStatus(HttpStatus.CREATED);

      markEmailVerified(userDTO);

      LoginRequestDTO loginDTO = new LoginRequestDTO(
              userDTO.email(),
              "WrongPassword123#"
      );

      MvcTestResult result = mockMvc.post()
              .uri("/users/auth/login")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(loginDTO))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.UNAUTHORIZED);
   }

   @Test
   void shouldRejectUnauthenticatedProfileAccess() {

      MvcTestResult result = mockMvc.get()
              .uri("/users/me")
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.UNAUTHORIZED);
   }

   @Test
   void shouldReturnAuthenticatedUserProfile() throws Exception {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(userDTO);

      MvcTestResult result = mockMvc.get()
              .uri("/users/me")
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(result).hasStatus(HttpStatus.OK);

      assertThat(result).bodyJson()
              .extractingPath("$.username")
              .isEqualTo(userDTO.username());
   }

   // Fixture para testes de login e rotas autenticadas.
   // O fluxo de confirmação de e-mail terá testes próprios.
   private void markEmailVerified(CreateUserDTO userDTO) {
      User user = repository.findByEmailOrUsername(
              userDTO.email(),
              userDTO.username()
      ).orElseThrow();

      user.setEmailVerified(true);
      repository.saveAndFlush(user);
      entityManager.clear();
   }

   private String createUserAndGetToken(CreateUserDTO userDTO) throws Exception {

      MvcTestResult signupResult = mockMvc.post()
              .uri("/users/auth/signup")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(userDTO))
              .exchange();

      assertThat(signupResult).hasStatus(HttpStatus.CREATED);

      markEmailVerified(userDTO);

      LoginRequestDTO loginDTO = new LoginRequestDTO(
              userDTO.email(),
              userDTO.password()
      );

      MvcTestResult loginResult = mockMvc.post()
              .uri("/users/auth/login")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(loginDTO))
              .exchange();

      assertThat(loginResult).hasStatus(HttpStatus.OK);

      return objectMapper.readTree(
              loginResult.getResponse().getContentAsString()
      ).get("accessToken").asText();
   }

   @Test
   void shouldReturnUserProfileById() throws Exception {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(userDTO);

      User user = repository.findByEmailOrUsername(
              userDTO.email(),
              userDTO.username()
      ).orElseThrow();

      MvcTestResult result = mockMvc.get()
              .uri("/users/{id}", user.getUuid())
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.OK);

      assertThat(result).bodyJson()
              .extractingPath("$.uuid")
              .isEqualTo(user.getUuid().toString());

      assertThat(result).bodyJson()
              .extractingPath("$.username")
              .isEqualTo(userDTO.username());
   }

   @Test
   void shouldReturnUserNotFound() throws Exception {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(userDTO);

      UUID nonexistentId = UUID.randomUUID();

      MvcTestResult result = mockMvc.get()
              .uri("/users/{id}", nonexistentId)
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.NOT_FOUND);

      assertThat(result).bodyJson()
              .extractingPath("$.message")
              .isEqualTo("Usuário não encontrado");
   }

   @Test
   void shouldUpdateUserProfile() throws Exception {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(userDTO);

      UpdateProfileDTO updateDTO = new UpdateProfileDTO(
              "Maria Souza",
              null,
              "mariasouza",
              "Minha nova biografia",
              PrivacyTypes.PRIVATE
      );

      MvcTestResult result = mockMvc.patch()
              .uri("/users/me")
              .header("Authorization", "Bearer " + token)
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(updateDTO))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.OK);

      entityManager.flush();
      entityManager.clear();

      User updatedUser = repository.findByEmailOrUsername(
              userDTO.email(),
              updateDTO.username()
      ).orElseThrow();

      assertThat(updatedUser.getName())
              .isEqualTo(updateDTO.name());

      assertThat(updatedUser.getEmail())
              .isEqualTo(userDTO.email());

      assertThat(updatedUser.getUsername())
              .isEqualTo(updateDTO.username());

      assertThat(updatedUser.getBio())
              .isEqualTo(updateDTO.bio());

      assertThat(updatedUser.getPrivacy())
              .isEqualTo(updateDTO.privacy());
   }

   @Test
   void shouldIgnoreEmailChangeThroughProfileUpdate() throws Exception {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      CreateUserDTO secondUserDTO = new CreateUserDTO(
              "João Silva",
              "joao@gmail.com",
              "joaosilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(userDTO);

      createUserAndGetToken(secondUserDTO);

      UpdateProfileDTO updateDTO = new UpdateProfileDTO(
              null,
              secondUserDTO.email(),
              null,
              null,
              null
      );

      MvcTestResult result = mockMvc.patch()
              .uri("/users/me")
              .header("Authorization", "Bearer " + token)
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(updateDTO))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.OK);

      entityManager.flush();
      entityManager.clear();

      User user = repository.findByEmailOrUsername(
              userDTO.email(),
              userDTO.username()
      ).orElseThrow();

      assertThat(user.getEmail())
              .isEqualTo(userDTO.email());
      assertThat(user.isEmailVerified()).isTrue();

      User secondUser = repository.findByEmailOrUsername(
              secondUserDTO.email(),
              secondUserDTO.username()
      ).orElseThrow();

      assertThat(secondUser.getEmail())
              .isEqualTo(secondUserDTO.email());
   }

   @Test
   void shouldRejectUpdateProfileWhenNameIsInvalid() throws Exception {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(userDTO);

      UpdateProfileDTO updateDTO = new UpdateProfileDTO(
              "",
              null,
              null,
              null,
              null
      );

      MvcTestResult result = mockMvc.patch()
              .uri("/users/me")
              .header("Authorization", "Bearer " + token)
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(updateDTO))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.BAD_REQUEST);

      User user = repository.findByEmailOrUsername(
              userDTO.email(),
              userDTO.username()
      ).orElseThrow();

      assertThat(user.getName())
              .isEqualTo(userDTO.name());
   }

   @Test
   void shouldUpdatePasswordSuccessfully() throws Exception {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(userDTO);

      UpdatePasswordDTO updateDTO = new UpdatePasswordDTO(
              userDTO.password(),
              "NewPassword123#"
      );

      MvcTestResult result = mockMvc.put()
              .uri("/users/me/password")
              .header("Authorization", "Bearer " + token)
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(updateDTO))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.NO_CONTENT);

      LoginRequestDTO loginDTO = new LoginRequestDTO(
              userDTO.email(),
              updateDTO.newPassword()
      );

      MvcTestResult loginResult = mockMvc.post()
              .uri("/users/auth/login")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(loginDTO))
              .exchange();

      assertThat(loginResult)
              .hasStatus(HttpStatus.OK);

      assertThat(loginResult).bodyJson()
              .extractingPath("$.accessToken")
              .asString()
              .isNotBlank();
   }

   @Test
   void shouldRejectUpdateWhenCurrentPasswordIsInvalid() throws Exception {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(userDTO);

      UpdatePasswordDTO updateDTO = new UpdatePasswordDTO(
              "WrongPassword123#",
              "NewPassword123#"
      );

      MvcTestResult result = mockMvc.put()
              .uri("/users/me/password")
              .header("Authorization", "Bearer " + token)
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(updateDTO))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.BAD_REQUEST);

      LoginRequestDTO loginDTO = new LoginRequestDTO(
              userDTO.email(),
              userDTO.password()
      );

      MvcTestResult loginResult = mockMvc.post()
              .uri("/users/auth/login")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(loginDTO))
              .exchange();

      assertThat(loginResult)
              .hasStatus(HttpStatus.OK);
   }

   @Test
   void shouldRejectUpdateWhenNewPasswordIsInvalid() throws Exception {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(userDTO);

      UpdatePasswordDTO updateDTO = new UpdatePasswordDTO(
              userDTO.password(),
              "123"
      );

      MvcTestResult result = mockMvc.put()
              .uri("/users/me/password")
              .header("Authorization", "Bearer " + token)
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(updateDTO))
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.BAD_REQUEST);

      LoginRequestDTO loginDTO = new LoginRequestDTO(
              userDTO.email(),
              userDTO.password()
      );

      MvcTestResult loginResult = mockMvc.post()
              .uri("/users/auth/login")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(loginDTO))
              .exchange();

      assertThat(loginResult)
              .hasStatus(HttpStatus.OK);
   }

   @Test
   void shouldUpdateProfilePicture() throws Exception {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(userDTO);

      MockMultipartFile photo = new MockMultipartFile(
              "photo",
              "profile.png",
              MediaType.IMAGE_PNG_VALUE,
              new byte[]{1, 2, 3}
      );

      String pictureKey = "profiles/test-picture.png";

      when(s3Service.uploadProfilePicture(any(MultipartFile.class)))
              .thenReturn(pictureKey);

      MvcTestResult result = mockMvc.put()
              .uri("/users/me/profile-picture")
              .multipart()
              .file(photo)
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.NO_CONTENT);

      User user = repository.findByEmailOrUsername(
              userDTO.email(),
              userDTO.username()
      ).orElseThrow();

      assertThat(user.getProfilePicture())
              .isEqualTo(pictureKey);
   }

   @Test
   void shouldFollowUserSuccessfully() throws Exception {

      CreateUserDTO firstUser = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      CreateUserDTO secondUser = new CreateUserDTO(
              "João Silva",
              "joao@gmail.com",
              "joaosilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(firstUser);

      createUserAndGetToken(secondUser);

      User follower = repository.findByEmailOrUsername(
              firstUser.email(),
              firstUser.username()
      ).orElseThrow();

      User followed = repository.findByEmailOrUsername(
              secondUser.email(),
              secondUser.username()
      ).orElseThrow();

      MvcTestResult result = mockMvc.post()
              .uri("/users/{id}/follow", followed.getUuid())
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.NO_CONTENT);

      MvcTestResult followersResult = mockMvc.get()
              .uri("/users/{id}/followers", followed.getUuid())
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(followersResult)
              .hasStatus(HttpStatus.OK);

      assertThat(followersResult).bodyJson()
              .extractingPath("$.content[*].username")
              .asArray()
              .containsExactly(firstUser.username());

      MvcTestResult followingResult = mockMvc.get()
              .uri("/users/{id}/following", follower.getUuid())
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(followingResult)
              .hasStatus(HttpStatus.OK);

      assertThat(followingResult).bodyJson()
              .extractingPath("$.content[*].username")
              .asArray()
              .containsExactly(secondUser.username());

      assertUserPageMetadata(followersResult, 0, 1);
      assertUserPageMetadata(followingResult, 0, 1);
   }

   @Test
   void shouldRejectFollowingYourself() throws Exception {

      CreateUserDTO userDTO = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(userDTO);

      User user = repository.findByEmailOrUsername(
              userDTO.email(),
              userDTO.username()
      ).orElseThrow();

      MvcTestResult result = mockMvc.post()
              .uri("/users/{id}/follow", user.getUuid())
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.BAD_REQUEST);
   }

   @Test
   void shouldUnfollowUserSuccessfully() throws Exception {

      CreateUserDTO firstUser = new CreateUserDTO(
              "Maria Silva",
              "maria@gmail.com",
              "mariasilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      CreateUserDTO secondUser = new CreateUserDTO(
              "João Silva",
              "joao@gmail.com",
              "joaosilva",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      String token = createUserAndGetToken(firstUser);

      createUserAndGetToken(secondUser);

      User follower = repository.findByEmailOrUsername(
              firstUser.email(),
              firstUser.username()
      ).orElseThrow();

      User followed = repository.findByEmailOrUsername(
              secondUser.email(),
              secondUser.username()
      ).orElseThrow();

      MvcTestResult followResult = mockMvc.post()
              .uri("/users/{id}/follow", followed.getUuid())
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(followResult)
              .hasStatus(HttpStatus.NO_CONTENT);

      MvcTestResult result = mockMvc.post()
              .uri("/users/{id}/unfollow", followed.getUuid())
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.NO_CONTENT);

      MvcTestResult followersResult = mockMvc.get()
              .uri("/users/{id}/followers", followed.getUuid())
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(followersResult)
              .hasStatus(HttpStatus.OK);

      assertEmptyUserPage(followersResult);

      MvcTestResult followingResult = mockMvc.get()
              .uri("/users/{id}/following", follower.getUuid())
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(followingResult)
              .hasStatus(HttpStatus.OK);

      assertEmptyUserPage(followingResult);
   }

   @Test
   void shouldRequestToFollowPrivateUser() throws Exception {

      FollowScenario scenario = createFollowScenario();

      UUID requestId = sendFollowRequest(scenario);

      assertThat(followRequestRepository.existsById(requestId))
              .isTrue();

      MvcTestResult followersResult = mockMvc.get()
              .uri("/users/{id}/followers", scenario.recipientId())
              .header("Authorization",
                      "Bearer " + scenario.recipientToken())
              .exchange();

      assertThat(followersResult)
              .hasStatus(HttpStatus.OK);

      assertEmptyUserPage(followersResult);

      MvcTestResult followingResult = mockMvc.get()
              .uri("/users/{id}/following", scenario.requesterId())
              .header("Authorization",
                      "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(followingResult)
              .hasStatus(HttpStatus.OK);

      assertEmptyUserPage(followingResult);
   }

   @Test
   void shouldReturnReceivedFollowRequests() throws Exception {

      FollowScenario scenario = createFollowScenario();

      UUID requestId = sendFollowRequest(scenario);

      MvcTestResult result = mockMvc.get()
              .uri("/users/me/follow-requests")
              .header("Authorization",
                      "Bearer " + scenario.recipientToken())
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.OK);

      assertThat(result).bodyJson()
              .extractingPath("$.content[0].uuid")
              .isEqualTo(requestId.toString());

      assertThat(result).bodyJson()
              .extractingPath("$.content[0].requester.username")
              .isEqualTo("mariasilva");

      assertUserPageMetadata(result, 0, 1);
   }

   @Test
   void shouldAcceptFollowRequestSuccessfully() throws Exception {

      FollowScenario scenario = createFollowScenario();

      UUID requestId = sendFollowRequest(scenario);

      MvcTestResult result = mockMvc.post()
              .uri("/users/me/follow-requests/{id}/accept", requestId)
              .header("Authorization",
                      "Bearer " + scenario.recipientToken())
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.NO_CONTENT);

      entityManager.flush();
      entityManager.clear();

      assertThat(followRequestRepository.existsById(requestId))
              .isFalse();

      MvcTestResult followersResult = mockMvc.get()
              .uri("/users/{id}/followers", scenario.recipientId())
              .header("Authorization",
                      "Bearer " + scenario.recipientToken())
              .exchange();

      assertThat(followersResult)
              .hasStatus(HttpStatus.OK);

      assertThat(followersResult).bodyJson()
              .extractingPath("$.content[*].username")
              .asArray()
              .containsExactly("mariasilva");

      MvcTestResult followingResult = mockMvc.get()
              .uri("/users/{id}/following", scenario.requesterId())
              .header("Authorization",
                      "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(followingResult)
              .hasStatus(HttpStatus.OK);

      assertThat(followingResult).bodyJson()
              .extractingPath("$.content[*].username")
              .asArray()
              .containsExactly("joaosilva");

      assertUserPageMetadata(followersResult, 0, 1);
      assertUserPageMetadata(followingResult, 0, 1);
   }

   @Test
   void shouldRejectFollowRequestSuccessfully() throws Exception {

      FollowScenario scenario = createFollowScenario();

      UUID requestId = sendFollowRequest(scenario);

      MvcTestResult result = mockMvc.post()
              .uri("/users/me/follow-requests/{id}/reject", requestId)
              .header("Authorization",
                      "Bearer " + scenario.recipientToken())
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.NO_CONTENT);

      entityManager.flush();
      entityManager.clear();

      assertThat(followRequestRepository.existsById(requestId))
              .isFalse();

      User recipient = repository.findById(
              scenario.recipientId()
      ).orElseThrow();

      User requester = repository.findById(
              scenario.requesterId()
      ).orElseThrow();

      assertThat(recipient.getFollowers()).isEmpty();
      assertThat(requester.getFollowing()).isEmpty();
   }

   @Test
   void shouldCancelPendingFollowRequestSuccessfully() throws Exception {

      FollowScenario scenario = createFollowScenario();

      UUID requestId = sendFollowRequest(scenario);

      MvcTestResult result = mockMvc.post()
              .uri("/users/{id}/unfollow", scenario.recipientId())
              .header("Authorization",
                      "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.NO_CONTENT);

      entityManager.flush();
      entityManager.clear();

      assertThat(followRequestRepository.existsById(requestId))
              .isFalse();

      User recipient = repository.findById(
              scenario.recipientId()
      ).orElseThrow();

      User requester = repository.findById(
              scenario.requesterId()
      ).orElseThrow();

      assertThat(recipient.getFollowers()).isEmpty();
      assertThat(requester.getFollowing()).isEmpty();
   }

   @Test
   void shouldNotDuplicateFollowRequests() throws Exception {

      FollowScenario scenario = createFollowScenario();

      UUID requestId = sendFollowRequest(scenario);

      MvcTestResult result = mockMvc.post()
              .uri("/users/{id}/follow", scenario.recipientId())
              .header("Authorization",
                      "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.NO_CONTENT);

      entityManager.flush();
      entityManager.clear();

      assertThat(followRequestRepository
              .findAllByRecipient_UuidOrderByCreatedAtDescUuidDesc(
                      scenario.recipientId(), Pageable.unpaged()
              ).getContent())
              .hasSize(1);

      assertThat(followRequestRepository.existsById(requestId))
              .isTrue();
   }

   @Test
   void shouldNotAcceptOwnSentFollowRequest() throws Exception {

      FollowScenario scenario = createFollowScenario();

      UUID requestId = sendFollowRequest(scenario);

      MvcTestResult result = mockMvc.post()
              .uri("/users/me/follow-requests/{id}/accept", requestId)
              .header("Authorization",
                      "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.FORBIDDEN);

      assertThat(followRequestRepository.existsById(requestId))
              .isTrue();
   }

   @Test
   void shouldNotRejectAnotherUsersFollowRequest() throws Exception {

      FollowScenario scenario = createFollowScenario();

      UUID requestId = sendFollowRequest(scenario);

      MvcTestResult result = mockMvc.post()
              .uri("/users/me/follow-requests/{id}/reject", requestId)
              .header("Authorization",
                      "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.FORBIDDEN);

      assertThat(followRequestRepository.existsById(requestId))
              .isTrue();
   }

   @Test
   void shouldNotSeeSentFollowRequestsAsReceived() throws Exception {

      FollowScenario scenario = createFollowScenario();

      sendFollowRequest(scenario);

      MvcTestResult result = mockMvc.get()
              .uri("/users/me/follow-requests")
              .header("Authorization",
                      "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.OK);

      assertEmptyUserPage(result);
   }

   @Test
   void shouldSearchUsersSuccessfully() throws Exception {

      FollowScenario scenario = createFollowScenario();

      CreateUserDTO usernameMatch = new CreateUserDTO(
              "Ana Souza",
              "ana@gmail.com",
              "silvaana",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      CreateUserDTO unrelatedUser = new CreateUserDTO(
              "Pedro Costa",
              "pedro@gmail.com",
              "pedrocosta",
              "Password123#",
              PrivacyTypes.PUBLIC
      );

      createUserAndGetToken(usernameMatch);
      createUserAndGetToken(unrelatedUser);

      entityManager.flush();
      entityManager.clear();

      MvcTestResult result = mockMvc.get()
              .uri("/users/search")
              .param("query", "SILVA")
              .header(
                      "Authorization",
                      "Bearer " + scenario.requesterToken()
              )
              .exchange();

      assertThat(result)
              .hasStatus(HttpStatus.OK)
              .hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);

      var body = objectMapper.readTree(
              result.getResponse().getContentAsString()
      );

      assertThat(body.path("content").isArray()).isTrue();
      assertThat(body.path("content").size()).isEqualTo(2);

      assertThat(result).bodyJson()
              .extractingPath("$.content[0].uuid")
              .isEqualTo(scenario.recipientId().toString());

      assertThat(result).bodyJson()
              .extractingPath("$.content[0].username")
              .isEqualTo("joaosilva");

      assertThat(result).bodyJson()
              .extractingPath("$.content[1].username")
              .isEqualTo("silvaana");

      assertThat(result).bodyJson()
              .doesNotHavePath("$.content[0].password");

      assertThat(result).bodyJson()
              .doesNotHavePath("$.content[0].email");

      assertUserPageMetadata(result, 0, 2);
   }

   private void assertUserPageMetadata(
           MvcTestResult result,
           int pageNumber,
           int totalElements
   ) {
      assertThat(result).bodyJson()
              .extractingPath("$.page.number")
              .isEqualTo(pageNumber);

      assertThat(result).bodyJson()
              .extractingPath("$.page.size")
              .isEqualTo(USER_PAGE_SIZE);

      assertThat(result).bodyJson()
              .extractingPath("$.page.totalElements")
              .isEqualTo(totalElements);

      assertThat(result).bodyJson()
              .extractingPath("$.page.totalPages")
              .isEqualTo((totalElements + USER_PAGE_SIZE - 1) / USER_PAGE_SIZE);
   }

   private void assertEmptyUserPage(MvcTestResult result) {
      assertThat(result).bodyJson()
              .extractingPath("$.content")
              .asArray()
              .isEmpty();

      assertUserPageMetadata(result, 0, 0);
   }

   private MvcTestResult assertUserPage(
           String token,
           String endpoint,
           int pageNumber,
           int totalElements,
           String contentPath,
           List<String> expectedValues
   ) {
      MvcTestResult result = mockMvc.get()
              .uri(endpoint)
              .param("page", String.valueOf(pageNumber))
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(result).hasStatus(HttpStatus.OK);

      if (expectedValues.isEmpty()) {
         assertThat(result).bodyJson()
                 .extractingPath("$.content")
                 .asArray()
                 .isEmpty();
      } else {
         assertThat(result).bodyJson()
                 .extractingPath(contentPath)
                 .asArray()
                 .containsExactlyElementsOf(expectedValues);
      }

      assertUserPageMetadata(result, pageNumber, totalElements);
      return result;
   }

   private void assertTwoUserPages(
           String token,
           String endpoint,
           String contentPath,
           List<String> expectedValues
   ) {
      assertThat(expectedValues).hasSize(USER_PAGE_SIZE + 1);

      assertUserPage(token, endpoint, 0, expectedValues.size(), contentPath,
              expectedValues.subList(0, USER_PAGE_SIZE));

      assertUserPage(token, endpoint, 1, expectedValues.size(), contentPath,
              expectedValues.subList(USER_PAGE_SIZE, expectedValues.size()));

      assertUserPage(token, endpoint, 2, expectedValues.size(), contentPath,
              List.of());
   }

   private record PaginationAccount(UUID uuid, String token) {}

   private PaginationAccount createPaginationAccount(
           String username,
           PrivacyTypes privacy
   ) throws Exception {
      CreateUserDTO dto = new CreateUserDTO(
              "Usuario Teste",
              username + "@example.com",
              username,
              "Password123#",
              privacy
      );

      String token = createUserAndGetToken(dto);

      User user = repository.findByEmailOrUsername(
              dto.email(), dto.username()
      ).orElseThrow();

      return new PaginationAccount(user.getUuid(), token);
   }

   private User persistPaginationUser(String username) {
      User user = new User();
      user.setName("Usuario Teste");
      user.setUsername(username);
      user.setEmail(username + "@example.com");
      user.setPassword("Password123#");
      user.setPrivacy(PrivacyTypes.PUBLIC);
      user.setEmailVerified(true);

      return repository.saveAndFlush(user);
   }

   private void flushAndClear() {
      entityManager.flush();
      entityManager.clear();
   }

   @Test
   void shouldPaginateSearchResultsWithoutReturningAuthenticatedUser()
           throws Exception {
      PaginationAccount requester = createPaginationAccount(
              "mammothowner", PrivacyTypes.PUBLIC
      );

      List<String> expectedUsernames = new ArrayList<>();

      for (int i = USER_PAGE_SIZE; i >= 0; i--) {
         String username = String.format("mammoth%02d", i);
         persistPaginationUser(username);
         expectedUsernames.add(username);
      }

      persistPaginationUser("unrelateduser");

      expectedUsernames.sort(String::compareTo);
      flushAndClear();

      String endpoint = "/users/search?query=MAMMOTH";

      assertTwoUserPages(requester.token(), endpoint,
              "$.content[*].username", expectedUsernames);
   }

   @Test
   void shouldReturnEmptyPageForInvalidSearchQuery()
           throws Exception {
      PaginationAccount requester = createPaginationAccount(
              "searchowner", PrivacyTypes.PUBLIC
      );

      persistPaginationUser("searchtarget");
      flushAndClear();

      MvcTestResult result = mockMvc.get()
              .uri("/users/search")
              .param("query", "s")
              .param("page", "1")
              .header("Authorization", "Bearer " + requester.token())
              .exchange();

      assertThat(result).hasStatus(HttpStatus.OK);

      assertThat(result).bodyJson()
              .extractingPath("$.content")
              .asArray()
              .isEmpty();

      assertUserPageMetadata(result, 1, 0);
   }

   @Test
   void shouldPaginateFollowersInUsernameOrder()
           throws Exception {
      PaginationAccount account = createPaginationAccount(
              "followersowner", PrivacyTypes.PUBLIC
      );

      User owner = repository.findById(account.uuid()).orElseThrow();

      List<String> expectedUsernames = new ArrayList<>();

      for (int i = USER_PAGE_SIZE; i >= 0; i--) {
         String username = String.format("follower%02d", i);
         User follower = persistPaginationUser(username);

         owner.getFollowers().add(follower);
         follower.getFollowing().add(owner);
         expectedUsernames.add(username);
      }

      persistPaginationUser("notafollower");
      repository.saveAndFlush(owner);

      expectedUsernames.sort(String::compareTo);
      flushAndClear();

      assertTwoUserPages(account.token(),
              "/users/" + account.uuid() + "/followers",
              "$.content[*].username", expectedUsernames);
   }

   @Test
   void shouldPaginateFollowingInUsernameOrder()
           throws Exception {
      PaginationAccount account = createPaginationAccount(
              "followingowner", PrivacyTypes.PUBLIC
      );

      User owner = repository.findById(account.uuid()).orElseThrow();

      List<String> expectedUsernames = new ArrayList<>();

      for (int i = USER_PAGE_SIZE; i >= 0; i--) {
         String username = String.format("following%02d", i);
         User followed = persistPaginationUser(username);

         followed.getFollowers().add(owner);
         owner.getFollowing().add(followed);
         repository.saveAndFlush(followed);

         expectedUsernames.add(username);
      }

      persistPaginationUser("notbeingfollowed");

      expectedUsernames.sort(String::compareTo);
      flushAndClear();

      assertTwoUserPages(account.token(),
              "/users/" + account.uuid() + "/following",
              "$.content[*].username", expectedUsernames);
   }

   @Test
   void shouldPaginateOnlyReceivedFollowRequestsInDescendingCreationOrder()
           throws Exception {
      PaginationAccount account = createPaginationAccount(
              "requestsowner", PrivacyTypes.PRIVATE
      );

      PaginationAccount anotherAccount = createPaginationAccount(
              "otherrecipient", PrivacyTypes.PRIVATE
      );

      User recipient = repository.findById(account.uuid()).orElseThrow();
      User otherRecipient = repository.findById(anotherAccount.uuid()).orElseThrow();

      List<FollowRequest> requests = new ArrayList<>();

      for (int i = 0; i <= USER_PAGE_SIZE; i++) {
         User requester = persistPaginationUser(
                 String.format("requester%02d", i)
         );

         FollowRequest request = FollowRequest.builder()
                 .requester(requester)
                 .recipient(recipient)
                 .build();

         requests.add(request);
      }

      List<UUID> requestIds = followRequestRepository.saveAllAndFlush(requests)
              .stream()
              .map(FollowRequest::getUuid)
              .toList();

      User differentRequester = persistPaginationUser("otherrequester");

      followRequestRepository.saveAndFlush(
              FollowRequest.builder()
                      .requester(differentRequester)
                      .recipient(otherRecipient)
                      .build()
      );

      followRequestRepository.saveAndFlush(
              FollowRequest.builder()
                      .requester(recipient)
                      .recipient(otherRecipient)
                      .build()
      );

      flushAndClear();

      List<String> expectedIds = followRequestRepository.findAllById(requestIds)
              .stream()
              .sorted(Comparator.comparing(FollowRequest::getCreatedAt)
                      .thenComparing(request -> request.getUuid().toString())
                      .reversed())
              .map(request -> request.getUuid().toString())
              .toList();

      assertTwoUserPages(account.token(), "/users/me/follow-requests",
              "$.content[*].uuid", expectedIds);
   }

   @Test
   void shouldReturnFollowingAndRequestedIdsAndUpdateAfterApproval()
           throws Exception {
      FollowScenario scenario = createFollowScenario();

      PaginationAccount publicAccount = createPaginationAccount(
              "publictarget", PrivacyTypes.PUBLIC
      );

      MvcTestResult followResult = mockMvc.post()
              .uri("/users/{id}/follow", publicAccount.uuid())
              .header("Authorization", "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(followResult).hasStatus(HttpStatus.NO_CONTENT);
      flushAndClear();

      UUID requestId = sendFollowRequest(scenario);

      MvcTestResult pendingResult = mockMvc.get()
              .uri("/users/me/follow-status")
              .header("Authorization", "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(pendingResult).hasStatus(HttpStatus.OK);

      assertThat(pendingResult).bodyJson()
              .extractingPath("$.following")
              .asArray()
              .containsExactly(publicAccount.uuid().toString());

      assertThat(pendingResult).bodyJson()
              .extractingPath("$.requested")
              .asArray()
              .containsExactly(scenario.recipientId().toString());

      MvcTestResult approvalResult = mockMvc.post()
              .uri("/users/me/follow-requests/{id}/accept", requestId)
              .header("Authorization", "Bearer " + scenario.recipientToken())
              .exchange();

      assertThat(approvalResult).hasStatus(HttpStatus.NO_CONTENT);
      flushAndClear();

      MvcTestResult approvedResult = mockMvc.get()
              .uri("/users/me/follow-status")
              .header("Authorization", "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(approvedResult).hasStatus(HttpStatus.OK);

      assertThat(approvedResult).bodyJson()
              .extractingPath("$.following")
              .asArray()
              .containsExactlyInAnyOrder(
                      publicAccount.uuid().toString(),
                      scenario.recipientId().toString()
              );

      assertThat(approvedResult).bodyJson()
              .extractingPath("$.requested")
              .asArray()
              .isEmpty();

      MvcTestResult unfollowResult = mockMvc.post()
              .uri("/users/{id}/unfollow", scenario.recipientId())
              .header("Authorization", "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(unfollowResult).hasStatus(HttpStatus.NO_CONTENT);
      flushAndClear();

      MvcTestResult finalResult = mockMvc.get()
              .uri("/users/me/follow-status")
              .header("Authorization", "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(finalResult).hasStatus(HttpStatus.OK);

      assertThat(finalResult).bodyJson()
              .extractingPath("$.following")
              .asArray()
              .containsExactly(publicAccount.uuid().toString());

      assertThat(finalResult).bodyJson()
              .extractingPath("$.requested")
              .asArray()
              .isEmpty();
   }
}
