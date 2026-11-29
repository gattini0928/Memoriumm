package com.memoriumm.repositories;

import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.Optional;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

@DataJpaTest
@Testcontainers
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE
)
class UserRepositoryTest {

 @Container
 @ServiceConnection
 static PostgreSQLContainer postgres =
         new PostgreSQLContainer("postgres:16");

 @Autowired
 private UserRepository repository;

 @Test
 void shouldReturnFalseWhenEmailDoesNotExist() {
 assertThat(
          repository.existsByEmail("teste@gmail.com")
  ).isFalse();
 }

 @Test
 void shouldFindUserByEmail() {

  User user = new User();
  user.setName("Maria Silva");
  user.setEmail("maria@gmail.com");
  user.setUsername("mariasilva");
  user.setPassword("Password123#");
  user.setPrivacy(PrivacyTypes.PUBLIC);

  repository.saveAndFlush(user);

  Optional<User> result = repository.findByEmailOrUsername(
          "maria@gmail.com",
          "inexistente"
  );

  assertThat(result).isPresent();
  assertThat(result.get().getEmail()).isEqualTo(user.getEmail());
 }

 @Test
 void shouldReturnFalseWhenUsernameDoesNotExist() {
  org.assertj.core.api.Assertions.assertThat(
          repository.existsByEmail("gattini0928")
  ).isFalse();
 }

 @Test
 void shouldFindUserByUsername() {

  User user = new User();
  user.setName("Maria Silva");
  user.setEmail("maria@gmail.com");
  user.setUsername("mariasilva");
  user.setPassword("Password123#");
  user.setPrivacy(PrivacyTypes.PUBLIC);

  repository.saveAndFlush(user);

  Optional<User> result = repository.findByEmailOrUsername(
          "inexistente@gmail.com",
          "mariasilva"
  );

  assertThat(result).isPresent();
  assertThat(result.get().getUsername()).isEqualTo(user.getUsername());
 }

 @Test
 void shouldReturnEmptyWhenEmailAndUsernameDoNotExist() {

  Optional<User> result = repository.findByEmailOrUsername(
          "inexistente@gmail.com",
          "inexistente"
  );

  assertThat(result).isEmpty();
 }
}