package com.memoriumm.repositories;

import com.memoriumm.entities.Memory;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.Optional;
import java.util.Set;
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

 private void flushAndClear() {
  entityManager.flush();
  entityManager.clear();
 }

 private void followUser(User follower, User followed) {

  followed.getFollowers().add(follower);
  follower.getFollowing().add(followed);

  repository.saveAndFlush(followed);
 }

 private Memory createMemory(User owner, String title) {

  Memory memory = Memory.builder()
          .user(owner)
          .title(title)
          .description("Uma memória especial.")
          .photo("memories/" + UUID.randomUUID() + ".jpg")
          .visibility(PrivacyTypes.PUBLIC)
          .pinned(false)
          .build();

  entityManager.persist(memory);
  entityManager.flush();

  return memory;
 }

 private void favoriteMemory(User user, Memory memory) {

  user.getFavorites().add(memory);

  repository.saveAndFlush(user);
 }

 private void assertPage(
         Page<User> page,
         int number,
         int size,
         long totalElements,
         UUID... expectedIds
 ) {
  assertThat(page.getNumber()).isEqualTo(number);
  assertThat(page.getSize()).isEqualTo(size);
  assertThat(page.getTotalElements()).isEqualTo(totalElements);
  assertThat(page.getTotalPages())
          .isEqualTo((int) ((totalElements + size - 1) / size));
  assertThat(page.getNumberOfElements()).isEqualTo(expectedIds.length);
  assertThat(page.hasNext()).isEqualTo(number + 1 < page.getTotalPages());

  assertThat(page.getContent())
          .extracting(User::getUuid)
          .containsExactly(expectedIds);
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

  flushAndClear();

  Page<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "Silva",
          PageRequest.of(0, 20)
  );

  assertPage(result, 0, 20, 1, target.getUuid());
 }

 @Test
 void shouldSearchUsersByPartialUsername() {

  User requester = createSearchUser("Requester", "requester");
  User target = createSearchUser("Maria Silva", "maria123");

  flushAndClear();

  Page<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "ria123",
          PageRequest.of(0, 20)
  );

  assertPage(result, 0, 20, 1, target.getUuid());
 }

 @Test
 void shouldSearchUsersIgnoringCase() {

  User requester = createSearchUser("Requester", "requester");

  User first = createSearchUser("Maria Silva", "silva123");
  User second = createSearchUser("Ana Souza", "maria123");

  flushAndClear();

  Page<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "MARIA",
          PageRequest.of(0, 20)
  );

  assertThat(result.getContent())
          .extracting(User::getUuid)
          .containsExactlyInAnyOrder(
                  first.getUuid(),
                  second.getUuid()
          );

  assertThat(result.getTotalElements()).isEqualTo(2);
 }

 @Test
 void shouldExcludeAuthenticatedUserFromSearchResults() {

  User requester = createSearchUser("Gabriel Silva", "gabriel123");
  User target = createSearchUser("Gabriel Souza", "gabriel456");

  flushAndClear();

  Page<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "gabriel",
          PageRequest.of(0, 20)
  );

  assertPage(result, 0, 20, 1, target.getUuid());
 }

 @Test
 void shouldReturnEmptyListWhenNoUsersMatchSearch() {

  User requester = createSearchUser("Requester", "requester");

  createSearchUser("Maria Silva", "maria123");

  flushAndClear();

  Page<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "inexistente",
          PageRequest.of(0, 20)
  );

  assertPage(result, 0, 20, 0);
 }

 @Test
 void shouldReturnSearchResultsOrderedByUsername() {

  User requester = createSearchUser("Requester", "requester");

  createSearchUser("Maria Silva", "maria003");
  createSearchUser("Maria Souza", "maria001");
  createSearchUser("Maria Costa", "maria002");

  flushAndClear();

  Page<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "maria",
          PageRequest.of(0, 20)
  );

  assertThat(result.getContent())
          .extracting(User::getUsername)
          .containsExactly(
                  "maria001",
                  "maria002",
                  "maria003"
          );

  assertThat(result.getTotalElements()).isEqualTo(3);
 }

 @Test
 void shouldLimitSearchResultsToTwentyUsers() {

  User requester = createSearchUser("Requester", "requester");

  for (int i = 0; i < 25; i++) {

   createSearchUser(
           "Search User " + i,
           String.format("searchuser%02d", i)
   );
  }

  flushAndClear();

  Page<User> result = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "searchuser",
          PageRequest.of(0, 20)
  );

  assertThat(result.getContent()).hasSize(20);

  assertThat(result.getContent().getFirst().getUsername())
          .isEqualTo("searchuser00");

  assertThat(result.getContent().getLast().getUsername())
          .isEqualTo("searchuser19");

  assertThat(result.getTotalElements()).isEqualTo(25);
  assertThat(result.getTotalPages()).isEqualTo(2);
  assertThat(result.getNumber()).isZero();
  assertThat(result.getSize()).isEqualTo(20);
  assertThat(result.hasNext()).isTrue();

  Page<User> secondPage = repository.findUserByNameOrUsername(
          requester.getUuid(),
          "searchuser",
          PageRequest.of(1, 20)
  );

  assertThat(secondPage.getContent())
          .extracting(User::getUsername)
          .containsExactly(
                  "searchuser20",
                  "searchuser21",
                  "searchuser22",
                  "searchuser23",
                  "searchuser24"
          );

  assertThat(secondPage.getNumber()).isEqualTo(1);
  assertThat(secondPage.getSize()).isEqualTo(20);
  assertThat(secondPage.getTotalElements()).isEqualTo(25);
  assertThat(secondPage.getTotalPages()).isEqualTo(2);
  assertThat(secondPage.isLast()).isTrue();

  assertPage(
          repository.findUserByNameOrUsername(
                  requester.getUuid(), "searchuser", PageRequest.of(2, 20)
          ),
          2, 20, 25
  );
 }

 @Test
 void shouldCreateUserWithUnverifiedEmail() {

  User user = createSearchUser("Maria Silva", "maria123");

  entityManager.clear();

  User persistedUser = repository.findById(user.getUuid())
          .orElseThrow();

  assertThat(persistedUser.isEmailVerified())
          .isFalse();
 }

 @Test
 void shouldPersistVerifiedEmail() {

  User user = createSearchUser("Maria Silva", "maria123");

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

  User user = createSearchUser("Maria Silva", "maria123");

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

 @Test
 void shouldPaginateSearchResultsAndExcludeRequesterFromTotal() {

  User requester = createSearchUser("Maria Requester", "maria000");

  User third = createSearchUser("Maria Costa", "maria003");
  User first = createSearchUser("Maria Silva", "maria001");
  User second = createSearchUser("Maria Souza", "maria002");

  createSearchUser("João Silva", "joao123");

  flushAndClear();

  assertPage(
          repository.findUserByNameOrUsername(
                  requester.getUuid(), "maria", PageRequest.of(0, 2)
          ),
          0, 2, 3,
          first.getUuid(), second.getUuid()
  );

  assertPage(
          repository.findUserByNameOrUsername(
                  requester.getUuid(), "maria", PageRequest.of(1, 2)
          ),
          1, 2, 3,
          third.getUuid()
  );
 }

 @Test
 void shouldFindOnlyIdsOfUsersFollowedByRequester() {

  User requester = createSearchUser("Requester", "requester");
  User firstFollowed = createSearchUser("First", "first");
  User secondFollowed = createSearchUser("Second", "second");
  User follower = createSearchUser("Follower", "follower");
  User unrelated = createSearchUser("Unrelated", "unrelated");

  followUser(requester, firstFollowed);
  followUser(requester, secondFollowed);
  followUser(follower, requester);
  followUser(firstFollowed, unrelated);

  flushAndClear();

  Set<UUID> result = repository.findFollowingIds(requester.getUuid());

  assertThat(result)
          .containsExactlyInAnyOrder(
                  firstFollowed.getUuid(),
                  secondFollowed.getUuid()
          )
          .doesNotContain(
                  requester.getUuid(),
                  follower.getUuid(),
                  unrelated.getUuid()
          );
 }

 @Test
 void shouldReturnEmptyFollowingIdsWhenUserFollowsNobody() {

  User requester = createSearchUser("Requester", "requester");
  User follower = createSearchUser("Follower", "follower");

  followUser(follower, requester);

  flushAndClear();

  assertThat(repository.findFollowingIds(requester.getUuid()))
          .isEmpty();
 }

 @Test
 void shouldReturnEmptyFollowingIdsWhenUserDoesNotExist() {

  assertThat(repository.findFollowingIds(UUID.randomUUID()))
          .isEmpty();
 }

 @Test
 void shouldPaginateFollowersOrderedByUsername() {

  User owner = createSearchUser("Owner", "owner");

  User third = createSearchUser("Third", "follower003");
  User first = createSearchUser("First", "follower001");
  User second = createSearchUser("Second", "follower002");

  User followed = createSearchUser("Followed", "followed");

  User anotherOwner = createSearchUser("Other", "other");
  User unrelated = createSearchUser("Unrelated", "unrelated");

  followUser(third, owner);
  followUser(first, owner);
  followUser(second, owner);
  followUser(owner, followed);
  followUser(unrelated, anotherOwner);

  flushAndClear();

  assertPage(
          repository.findFollowers(owner.getUuid(), PageRequest.of(0, 2)),
          0, 2, 3,
          first.getUuid(), second.getUuid()
  );

  assertPage(
          repository.findFollowers(owner.getUuid(), PageRequest.of(1, 2)),
          1, 2, 3,
          third.getUuid()
  );

  assertPage(
          repository.findFollowers(owner.getUuid(), PageRequest.of(2, 2)),
          2, 2, 3
  );
 }

 @Test
 void shouldReturnEmptyFollowersPageWhenUserHasNoFollowers() {

  User owner = createSearchUser("Owner", "owner");
  User followed = createSearchUser("Followed", "followed");

  followUser(owner, followed);

  flushAndClear();

  assertPage(
          repository.findFollowers(owner.getUuid(), PageRequest.of(0, 20)),
          0, 20, 0
  );
 }

 @Test
 void shouldReturnEmptyFollowersPageWhenUserDoesNotExist() {

  assertPage(
          repository.findFollowers(UUID.randomUUID(), PageRequest.of(0, 20)),
          0, 20, 0
  );
 }

 @Test
 void shouldPaginateFollowingOrderedByUsername() {

  User owner = createSearchUser("Owner", "owner");

  User third = createSearchUser("Third", "followed003");
  User first = createSearchUser("First", "followed001");
  User second = createSearchUser("Second", "followed002");

  User follower = createSearchUser("Follower", "follower");

  User anotherOwner = createSearchUser("Other", "other");
  User unrelated = createSearchUser("Unrelated", "unrelated");

  followUser(owner, third);
  followUser(owner, first);
  followUser(owner, second);
  followUser(follower, owner);
  followUser(anotherOwner, unrelated);

  flushAndClear();

  assertPage(
          repository.findFollowing(owner.getUuid(), PageRequest.of(0, 2)),
          0, 2, 3,
          first.getUuid(), second.getUuid()
  );

  assertPage(
          repository.findFollowing(owner.getUuid(), PageRequest.of(1, 2)),
          1, 2, 3,
          third.getUuid()
  );

  assertPage(
          repository.findFollowing(owner.getUuid(), PageRequest.of(2, 2)),
          2, 2, 3
  );
 }

 @Test
 void shouldReturnEmptyFollowingPageWhenUserFollowsNobody() {

  User owner = createSearchUser("Owner", "owner");
  User follower = createSearchUser("Follower", "follower");

  followUser(follower, owner);

  flushAndClear();

  assertPage(
          repository.findFollowing(owner.getUuid(), PageRequest.of(0, 20)),
          0, 20, 0
  );
 }

 @Test
 void shouldReturnEmptyFollowingPageWhenUserDoesNotExist() {

  assertPage(
          repository.findFollowing(UUID.randomUUID(), PageRequest.of(0, 20)),
          0, 20, 0
  );
 }

 @Test
 void shouldFindOnlyMemoryIdsFavoritedByRequester() {

  User requester = createSearchUser("Requester", "requester");
  User author = createSearchUser("Author", "author");
  User other = createSearchUser("Other", "other");

  Memory ownFavorite = createMemory(requester, "Minha favorita");
  Memory otherFavorite = createMemory(author, "Favorita de outro autor");
  Memory notFavorited = createMemory(requester, "Memória não favoritada");
  Memory anotherUsersFavorite = createMemory(author, "Favorita de outro usuário");

  favoriteMemory(requester, ownFavorite);
  favoriteMemory(requester, otherFavorite);
  favoriteMemory(other, otherFavorite);
  favoriteMemory(other, anotherUsersFavorite);

  flushAndClear();

  Set<UUID> result = repository.findFavoriteIds(requester.getUuid());

  assertThat(result)
          .containsExactlyInAnyOrder(
                  ownFavorite.getUuid(),
                  otherFavorite.getUuid()
          )
          .doesNotContain(
                  notFavorited.getUuid(),
                  anotherUsersFavorite.getUuid()
          );
 }

 @Test
 void shouldReturnEmptyFavoriteIdsWhenUserHasNoFavorites() {

  User requester = createSearchUser("Requester", "requester");
  User other = createSearchUser("Other", "other");

  Memory memory = createMemory(requester, "Minha memória");

  favoriteMemory(other, memory);

  flushAndClear();

  assertThat(repository.findFavoriteIds(requester.getUuid()))
          .isEmpty();
 }

 @Test
 void shouldReturnEmptyFavoriteIdsWhenUserDoesNotExist() {

  assertThat(repository.findFavoriteIds(UUID.randomUUID()))
          .isEmpty();
 }
}
