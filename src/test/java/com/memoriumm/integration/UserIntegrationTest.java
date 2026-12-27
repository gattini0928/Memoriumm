package com.memoriumm.integration;

import com.memoriumm.dtos.LoginRequestDTO;
import com.memoriumm.dtos.UpdatePasswordDTO;
import com.memoriumm.dtos.UpdateProfileDTO;
import com.memoriumm.entities.User;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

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
              .findAllByRecipient_Uuid(scenario.recipientId())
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
              .extractingPath("$[*].username")
              .asArray()
              .containsExactly(firstUser.username());

      MvcTestResult followingResult = mockMvc.get()
              .uri("/users/{id}/following", follower.getUuid())
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(followingResult)
              .hasStatus(HttpStatus.OK);

      assertThat(followingResult).bodyJson()
              .extractingPath("$[*].username")
              .asArray()
              .containsExactly(secondUser.username());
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

      assertThat(followersResult).bodyJson()
              .isEqualTo("[]");

      MvcTestResult followingResult = mockMvc.get()
              .uri("/users/{id}/following", follower.getUuid())
              .header("Authorization", "Bearer " + token)
              .exchange();

      assertThat(followingResult)
              .hasStatus(HttpStatus.OK);

      assertThat(followingResult).bodyJson()
              .isEqualTo("[]");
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

      assertThat(followersResult).bodyJson()
              .isEqualTo("[]");

      MvcTestResult followingResult = mockMvc.get()
              .uri("/users/{id}/following", scenario.requesterId())
              .header("Authorization",
                      "Bearer " + scenario.requesterToken())
              .exchange();

      assertThat(followingResult)
              .hasStatus(HttpStatus.OK);

      assertThat(followingResult).bodyJson()
              .isEqualTo("[]");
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
              .extractingPath("$[0].uuid")
              .isEqualTo(requestId.toString());

      assertThat(result).bodyJson()
              .extractingPath("$[0].requester.username")
              .isEqualTo("mariasilva");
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
              .extractingPath("$[*].username")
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
              .extractingPath("$[*].username")
              .asArray()
              .containsExactly("joaosilva");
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
              .findAllByRecipient_Uuid(scenario.recipientId()))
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

      assertThat(result).bodyJson()
              .isEqualTo("[]");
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

      assertThat(body.isArray()).isTrue();
      assertThat(body.size()).isEqualTo(2);

      assertThat(result).bodyJson()
              .extractingPath("$[0].uuid")
              .isEqualTo(scenario.recipientId().toString());

      assertThat(result).bodyJson()
              .extractingPath("$[0].username")
              .isEqualTo("joaosilva");

      assertThat(result).bodyJson()
              .extractingPath("$[1].username")
              .isEqualTo("silvaana");

      assertThat(result).bodyJson()
              .doesNotHavePath("$[0].password");

      assertThat(result).bodyJson()
              .doesNotHavePath("$[0].email");
   }
}
