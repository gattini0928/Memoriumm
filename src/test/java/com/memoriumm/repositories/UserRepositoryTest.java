package com.memoriumm.repositories;

import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Limit;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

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

 @Autowired
 private EntityManager entityManager;

 private User createSearchUser(String name, String username) {

  User user = new User();

  user.setName(name);
  user.setUsername(username);
  user.setEmail(username + "@gmail.com");
  user.setPassword("Password123#");
  user.setPrivacy(PrivacyTypes.PUBLIC);

  return repository.saveAndFlush(user);
 }

 @Test
 void shouldReturnFalseWhenEmailDoesNotExist() {

  assertThat(
          repository.existsByEmail("teste@gmail.com")
  ).isFalse();
 }

 @Test
 void shouldReturnTrueWhenEmailExists() {

  User user = createSearchUser("Maria Silva", "maria123");

  assertThat(
          repository.existsByEmail(user.getEmail())
  ).isTrue();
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

  assertThat(result.get().getEmail())
          .isEqualTo(user.getEmail());
 }

 @Test
 void shouldReturnFalseWhenUsernameDoesNotExist() {

  assertThat(
          repository.existsByUsername("gattini0928")
  ).isFalse();
 }

 @Test
 void shouldReturnTrueWhenUsernameExists() {

  User user = createSearchUser("Maria Silva", "maria123");

  assertThat(
          repository.existsByUsername(user.getUsername())
  ).isTrue();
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

  assertThat(result.get().getUsername())
          .isEqualTo(user.getUsername());
 }

 @Test
 void shouldReturnEmptyWhenEmailAndUsernameDoNotExist() {

  Optional<User> result = repository.findByEmailOrUsername(
          "inexistente@gmail.com",
          "inexistente"
  );

  assertThat(result).isEmpty();
 }

 @Test
 void shouldSearchUsersByPartialName() {

  User requester = createSearchUser("Requester", "requester");
  User target = createSearchUser("Maria Silva", "maria123");

  List<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "Silva",
          Limit.of(20)
  );

  assertThat(result).hasSize(1);

  assertThat(result.getFirst().getUuid())
          .isEqualTo(target.getUuid());
 }

 @Test
 void shouldSearchUsersByPartialUsername() {

  User requester = createSearchUser("Requester", "requester");
  User target = createSearchUser("Maria Silva", "maria123");

  List<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "ria123",
          Limit.of(20)
  );

  assertThat(result).hasSize(1);

  assertThat(result.getFirst().getUuid())
          .isEqualTo(target.getUuid());
 }

 @Test
 void shouldSearchUsersIgnoringCase() {

  User requester = createSearchUser(
          "Requester",
          "requester"
  );

  User first = createSearchUser(
          "Maria Silva",
          "silva123"
  );

  User second = createSearchUser(
          "Ana Souza",
          "maria123"
  );

  List<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "MARIA",
          Limit.of(20)
  );

  assertThat(result)
          .extracting(User::getUuid)
          .containsExactlyInAnyOrder(
                  first.getUuid(),
                  second.getUuid()
          );
 }

 @Test
 void shouldExcludeAuthenticatedUserFromSearchResults() {

  User requester = createSearchUser(
          "Gabriel Silva",
          "gabriel123"
  );

  User target = createSearchUser(
          "Gabriel Souza",
          "gabriel456"
  );

  List<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "gabriel",
          Limit.of(20)
  );

  assertThat(result)
          .extracting(User::getUuid)
          .containsExactly(target.getUuid())
          .doesNotContain(requester.getUuid());
 }

 @Test
 void shouldReturnEmptyListWhenNoUsersMatchSearch() {

  User requester = createSearchUser(
          "Requester",
          "requester"
  );

  createSearchUser("Maria Silva", "maria123");

  List<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "inexistente",
          Limit.of(20)
  );

  assertThat(result).isEmpty();
 }

 @Test
 void shouldReturnSearchResultsOrderedByUsername() {

  User requester = createSearchUser(
          "Requester",
          "requester"
  );

  createSearchUser("Maria Silva", "maria003");
  createSearchUser("Maria Souza", "maria001");
  createSearchUser("Maria Costa", "maria002");

  List<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "maria",
          Limit.of(20)
  );

  assertThat(result)
          .extracting(User::getUsername)
          .containsExactly(
                  "maria001",
                  "maria002",
                  "maria003"
          );
 }

 @Test
 void shouldLimitSearchResultsToTwentyUsers() {

  User requester = createSearchUser(
          "Requester",
          "requester"
  );

  for (int i = 0; i < 25; i++) {

   createSearchUser(
           "Search User " + i,
           String.format("searchuser%02d", i)
   );
  }

  List<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "searchuser",
          Limit.of(20)
  );

  assertThat(result).hasSize(20);

  assertThat(result.getFirst().getUsername())
          .isEqualTo("searchuser00");

  assertThat(result.getLast().getUsername())
          .isEqualTo("searchuser19");
 }

 @Test
 void shouldCreateUserWithUnverifiedEmail() {

  User user = createSearchUser(
          "Maria Silva",
          "maria123"
  );

  entityManager.clear();

  User persistedUser = repository.findById(user.getUuid())
          .orElseThrow();

  assertThat(persistedUser.isEmailVerified())
          .isFalse();
 }

 @Test
 void shouldPersistVerifiedEmail() {

  User user = createSearchUser(
          "Maria Silva",
          "maria123"
  );

  user.setEmailVerified(true);

  repository.saveAndFlush(user);

  entityManager.clear();

  User persistedUser = repository.findById(user.getUuid())
          .orElseThrow();

  assertThat(persistedUser.isEmailVerified())
          .isTrue();
 }

 @Test
 void shouldFindUserForUpdate() {

  User user = createSearchUser(
          "Maria Silva",
          "maria123"
  );

  entityManager.clear();

  Optional<User> result = repository.findUserForUpdate(
          user.getUuid()
  );

  assertThat(result).isPresent();

  assertThat(result.get().getUuid())
          .isEqualTo(user.getUuid());
 }

 @Test
 void shouldReturnEmptyWhenUserForUpdateDoesNotExist() {

  Optional<User> result = repository.findUserForUpdate(
          UUID.randomUUID()
  );

  assertThat(result).isEmpty();
 }
}