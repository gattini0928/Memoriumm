package com.memoriumm.integration;

import com.memoriumm.dtos.LoginRequestDTO;
import com.memoriumm.entities.User;
import com.memoriumm.exception.UserNotFoundException;
import com.memoriumm.repositories.UserRepository;
import com.memoriumm.services.S3Service;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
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

@SpringBootTest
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

   @MockitoBean
   private S3Service s3Service;

   @Test
   void contextLoads() {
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

   private String createUserAndGetToken(CreateUserDTO userDTO) throws Exception {

      MvcTestResult signupResult = mockMvc.post()
              .uri("/users/auth/signup")
              .contentType(MediaType.APPLICATION_JSON)
              .content(objectMapper.writeValueAsString(userDTO))
              .exchange();

      assertThat(signupResult).hasStatus(HttpStatus.CREATED);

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

}


