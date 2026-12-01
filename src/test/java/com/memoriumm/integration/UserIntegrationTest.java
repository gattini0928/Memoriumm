package com.memoriumm.integration;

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
}


