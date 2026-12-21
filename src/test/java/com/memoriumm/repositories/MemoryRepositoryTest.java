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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@DataJpaTest
@Testcontainers
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE
)
class MemoryRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16");

    @Autowired
    private MemoryRepository repository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User createUser(PrivacyTypes privacy) {
        String identifier = UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 24);

        User user = User.builder()
                .name("Gabriel Gattini")
                .email(identifier + "@example.com")
                .username(identifier)
                .password("Password123!")
                .privacy(privacy)
                .build();

        return userRepository.saveAndFlush(user);
    }

    private Memory createMemory(
            User user,
            String title,
            PrivacyTypes visibility,
            boolean pinned,
            LocalDateTime createdAt
    ) {
        Memory memory = Memory.builder()
                .user(user)
                .title(title)
                .description("Uma memória especial.")
                .photo("memories/photo.jpg")
                .visibility(visibility)
                .pinned(pinned)
                .build();

        memory = repository.saveAndFlush(memory);

        entityManager.createQuery("""
                UPDATE Memory m
                SET m.createdAt = :createdAt
                WHERE m.uuid = :memoryID
                """)
                .setParameter("createdAt", createdAt)
                .setParameter("memoryID", memory.getUuid())
                .executeUpdate();

        entityManager.refresh(memory);

        return memory;
    }

    private void followUser(User follower, User followed) {
        followed.getFollowers().add(follower);
        follower.getFollowing().add(followed);

        userRepository.saveAndFlush(followed);
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private List<Memory> findForYou(UUID viewerID) {
        flushAndClear();

        return repository.findForYouMemories(
                viewerID,
                PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC
        );
    }

    private List<Memory> findFollowing(UUID viewerID) {
        flushAndClear();

        return repository
                .findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDesc(
                        PrivacyTypes.PUBLIC,
                        viewerID
                );
    }

    @Test
    void shouldFindAllMemoriesBelongingToUser() {
        User user = createUser(PrivacyTypes.PUBLIC);
        User anotherUser = createUser(PrivacyTypes.PUBLIC);

        LocalDateTime now = LocalDateTime.now();

        Memory first = createMemory(
                user, "Primeira memória",
                PrivacyTypes.PUBLIC, false, now.minusDays(2)
        );

        Memory second = createMemory(
                user, "Segunda memória",
                PrivacyTypes.PUBLIC, false, now.minusDays(1)
        );

        createMemory(
                anotherUser, "Outra memória",
                PrivacyTypes.PUBLIC, false, now
        );

        flushAndClear();

        List<Memory> result =
                repository.findAllByUser_UuidOrderByCreatedAtDesc(
                        user.getUuid()
                );

        assertThat(result)
                .extracting(Memory::getUuid)
                .containsExactly(
                        second.getUuid(),
                        first.getUuid()
                );
    }

    @Test
    void shouldReturnUserMemoriesOrderedByCreatedAtDesc() {
        User user = createUser(PrivacyTypes.PUBLIC);

        LocalDateTime now = LocalDateTime.now();

        Memory oldest = createMemory(
                user, "Memória antiga",
                PrivacyTypes.PUBLIC, false, now.minusDays(3)
        );

        Memory newest = createMemory(
                user, "Memória recente",
                PrivacyTypes.PUBLIC, false, now.minusDays(1)
        );

        Memory middle = createMemory(
                user, "Memória intermediária",
                PrivacyTypes.PUBLIC, false, now.minusDays(2)
        );

        flushAndClear();

        List<Memory> result =
                repository.findAllByUser_UuidOrderByCreatedAtDesc(
                        user.getUuid()
                );

        assertThat(result)
                .extracting(Memory::getUuid)
                .containsExactly(
                        newest.getUuid(),
                        middle.getUuid(),
                        oldest.getUuid()
                );
    }

    @Test
    void shouldFindPublicAndPrivateUserMemories() {
        User user = createUser(PrivacyTypes.PRIVATE);

        LocalDateTime now = LocalDateTime.now();

        Memory publicMemory = createMemory(
                user, "Memória pública",
                PrivacyTypes.PUBLIC, false, now.minusDays(1)
        );

        Memory privateMemory = createMemory(
                user, "Memória privada",
                PrivacyTypes.PRIVATE, false, now
        );

        flushAndClear();

        List<Memory> result =
                repository.findAllByUser_UuidOrderByCreatedAtDesc(
                        user.getUuid()
                );

        assertThat(result)
                .extracting(Memory::getUuid)
                .containsExactly(
                        privateMemory.getUuid(),
                        publicMemory.getUuid()
                );
    }

    @Test
    void shouldFindPinnedAndUnpinnedUserMemories() {
        User user = createUser(PrivacyTypes.PUBLIC);

        LocalDateTime now = LocalDateTime.now();

        Memory pinned = createMemory(
                user, "Memória fixada",
                PrivacyTypes.PUBLIC, true, now.minusDays(1)
        );

        Memory unpinned = createMemory(
                user, "Memória normal",
                PrivacyTypes.PUBLIC, false, now
        );

        flushAndClear();

        List<Memory> result =
                repository.findAllByUser_UuidOrderByCreatedAtDesc(
                        user.getUuid()
                );

        assertThat(result)
                .extracting(Memory::getUuid)
                .containsExactly(
                        unpinned.getUuid(),
                        pinned.getUuid()
                );
    }

    @Test
    void shouldReturnEmptyListWhenUserHasNoMemories() {
        User user = createUser(PrivacyTypes.PUBLIC);

        flushAndClear();

        assertThat(
                repository.findAllByUser_UuidOrderByCreatedAtDesc(
                        user.getUuid()
                )
        ).isEmpty();
    }

    @Test
    void shouldReturnEmptyListWhenMemoryOwnerDoesNotExist() {
        assertThat(
                repository.findAllByUser_UuidOrderByCreatedAtDesc(
                        UUID.randomUUID()
                )
        ).isEmpty();
    }

    @Test
    void shouldFindOnlyPinnedUserMemories() {
        User user = createUser(PrivacyTypes.PUBLIC);

        LocalDateTime now = LocalDateTime.now();

        Memory pinned = createMemory(
                user, "Memória fixada",
                PrivacyTypes.PUBLIC, true, now
        );

        createMemory(
                user, "Memória normal",
                PrivacyTypes.PUBLIC, false, now
        );

        flushAndClear();

        assertThat(
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDesc(
                        user.getUuid()
                )
        ).extracting(Memory::getUuid)
                .containsExactly(pinned.getUuid());
    }

    @Test
    void shouldExcludePinnedMemoriesFromOtherUsers() {
        User user = createUser(PrivacyTypes.PUBLIC);
        User anotherUser = createUser(PrivacyTypes.PUBLIC);

        LocalDateTime now = LocalDateTime.now();

        Memory pinned = createMemory(
                user, "Minha memória",
                PrivacyTypes.PUBLIC, true, now
        );

        createMemory(
                anotherUser, "Outra memória",
                PrivacyTypes.PUBLIC, true, now
        );

        flushAndClear();

        assertThat(
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDesc(
                        user.getUuid()
                )
        ).extracting(Memory::getUuid)
                .containsExactly(pinned.getUuid());
    }

    @Test
    void shouldReturnPinnedMemoriesOrderedByCreatedAtDesc() {
        User user = createUser(PrivacyTypes.PUBLIC);

        LocalDateTime now = LocalDateTime.now();

        Memory oldest = createMemory(
                user, "Fixada antiga",
                PrivacyTypes.PUBLIC, true, now.minusDays(3)
        );

        Memory newest = createMemory(
                user, "Fixada recente",
                PrivacyTypes.PUBLIC, true, now.minusDays(1)
        );

        Memory middle = createMemory(
                user, "Fixada intermediária",
                PrivacyTypes.PUBLIC, true, now.minusDays(2)
        );

        flushAndClear();

        assertThat(
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDesc(
                        user.getUuid()
                )
        ).extracting(Memory::getUuid)
                .containsExactly(
                        newest.getUuid(),
                        middle.getUuid(),
                        oldest.getUuid()
                );
    }

    @Test
    void shouldFindPublicAndPrivatePinnedMemories() {
        User user = createUser(PrivacyTypes.PRIVATE);

        LocalDateTime now = LocalDateTime.now();

        Memory publicMemory = createMemory(
                user, "Fixada pública",
                PrivacyTypes.PUBLIC, true, now.minusDays(1)
        );

        Memory privateMemory = createMemory(
                user, "Fixada privada",
                PrivacyTypes.PRIVATE, true, now
        );

        flushAndClear();

        assertThat(
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDesc(
                        user.getUuid()
                )
        ).extracting(Memory::getUuid)
                .containsExactly(
                        privateMemory.getUuid(),
                        publicMemory.getUuid()
                );
    }

    @Test
    void shouldReturnEmptyListWhenUserHasNoPinnedMemories() {
        User user = createUser(PrivacyTypes.PUBLIC);

        createMemory(
                user, "Memória normal",
                PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        flushAndClear();

        assertThat(
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDesc(
                        user.getUuid()
                )
        ).isEmpty();
    }

    @Test
    void shouldReturnEmptyPinnedListWhenUserDoesNotExist() {
        assertThat(
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDesc(
                        UUID.randomUUID()
                )
        ).isEmpty();
    }

    @Test
    void shouldIncludePublicMemoriesFromPublicUsersInForYou() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);

        Memory memory = createMemory(
                author, "Memória pública",
                PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        assertThat(findForYou(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactly(memory.getUuid());
    }

    @Test
    void shouldExcludePrivateMemoriesFromPublicUsersInForYou() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);

        createMemory(
                author, "Memória privada",
                PrivacyTypes.PRIVATE, false, LocalDateTime.now()
        );

        assertThat(findForYou(viewer.getUuid())).isEmpty();
    }

    @Test
    void shouldExcludePublicMemoriesFromUnfollowedPrivateUsersInForYou() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PRIVATE);

        createMemory(
                author, "Memória pública",
                PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        assertThat(findForYou(viewer.getUuid())).isEmpty();
    }

    @Test
    void shouldIncludePublicMemoriesFromFollowedPrivateUsersInForYou() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PRIVATE);

        followUser(viewer, author);

        Memory memory = createMemory(
                author, "Memória pública",
                PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        assertThat(findForYou(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactly(memory.getUuid());
    }

    @Test
    void shouldExcludePrivateMemoriesFromFollowedPrivateUsersInForYou() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PRIVATE);

        followUser(viewer, author);

        createMemory(
                author, "Memória privada",
                PrivacyTypes.PRIVATE, false, LocalDateTime.now()
        );

        assertThat(findForYou(viewer.getUuid())).isEmpty();
    }

    @Test
    void shouldIncludeOwnPublicMemoriesInForYou() {
        User viewer = createUser(PrivacyTypes.PUBLIC);

        Memory memory = createMemory(
                viewer, "Minha memória",
                PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        assertThat(findForYou(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactly(memory.getUuid());
    }

    @Test
    void shouldIncludeOwnPublicMemoriesWhenProfileIsPrivateInForYou() {
        User viewer = createUser(PrivacyTypes.PRIVATE);

        Memory memory = createMemory(
                viewer, "Minha memória pública",
                PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        assertThat(findForYou(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactly(memory.getUuid());
    }

    @Test
    void shouldExcludeOwnPrivateMemoriesFromForYou() {
        User viewer = createUser(PrivacyTypes.PRIVATE);

        createMemory(
                viewer, "Minha memória privada",
                PrivacyTypes.PRIVATE, false, LocalDateTime.now()
        );

        assertThat(findForYou(viewer.getUuid())).isEmpty();
    }

    @Test
    void shouldNotReturnDuplicateMemoriesInForYou() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);
        User anotherFollower = createUser(PrivacyTypes.PUBLIC);

        followUser(viewer, author);
        followUser(anotherFollower, author);

        Memory memory = createMemory(
                author, "Memória pública",
                PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        assertThat(findForYou(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactly(memory.getUuid());
    }

    @Test
    void shouldReturnOnlyEligibleMemoriesInForYou() {
        User viewer = createUser(PrivacyTypes.PRIVATE);
        User publicAuthor = createUser(PrivacyTypes.PUBLIC);
        User followedPrivateAuthor = createUser(PrivacyTypes.PRIVATE);
        User unfollowedPrivateAuthor = createUser(PrivacyTypes.PRIVATE);

        followUser(viewer, followedPrivateAuthor);

        LocalDateTime now = LocalDateTime.now();

        Memory publicMemory = createMemory(
                publicAuthor, "Memória pública",
                PrivacyTypes.PUBLIC, false, now
        );

        Memory followedMemory = createMemory(
                followedPrivateAuthor, "Memória de seguido",
                PrivacyTypes.PUBLIC, false, now
        );

        Memory ownMemory = createMemory(
                viewer, "Minha memória",
                PrivacyTypes.PUBLIC, false, now
        );

        createMemory(
                publicAuthor, "Memória privada",
                PrivacyTypes.PRIVATE, false, now
        );

        createMemory(
                followedPrivateAuthor, "Memória privada de seguido",
                PrivacyTypes.PRIVATE, false, now
        );

        createMemory(
                unfollowedPrivateAuthor, "Memória inacessível",
                PrivacyTypes.PUBLIC, false, now
        );

        createMemory(
                viewer, "Minha memória privada",
                PrivacyTypes.PRIVATE, false, now
        );

        assertThat(findForYou(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactlyInAnyOrder(
                        publicMemory.getUuid(),
                        followedMemory.getUuid(),
                        ownMemory.getUuid()
                );
    }

    @Test
    void shouldReturnEmptyForYouWhenNoMemoriesExist() {
        User viewer = createUser(PrivacyTypes.PUBLIC);

        assertThat(findForYou(viewer.getUuid())).isEmpty();
    }

    @Test
    void shouldIncludePinnedAndUnpinnedMemoriesInForYou() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);

        LocalDateTime now = LocalDateTime.now();

        Memory pinned = createMemory(
                author, "Memória fixada",
                PrivacyTypes.PUBLIC, true, now
        );

        Memory unpinned = createMemory(
                author, "Memória normal",
                PrivacyTypes.PUBLIC, false, now
        );

        assertThat(findForYou(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactlyInAnyOrder(
                        pinned.getUuid(),
                        unpinned.getUuid()
                );
    }

    @Test
    void shouldIncludePublicMemoriesFromFollowedPublicUsers() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);

        followUser(viewer, author);

        Memory memory = createMemory(
                author, "Memória pública",
                PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        assertThat(findFollowing(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactly(memory.getUuid());
    }

    @Test
    void shouldIncludePublicMemoriesFromFollowedPrivateUsers() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PRIVATE);

        followUser(viewer, author);

        Memory memory = createMemory(
                author, "Memória pública",
                PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        assertThat(findFollowing(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactly(memory.getUuid());
    }

    @Test
    void shouldExcludePrivateMemoriesFromFollowedUsers() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User publicAuthor = createUser(PrivacyTypes.PUBLIC);
        User privateAuthor = createUser(PrivacyTypes.PRIVATE);

        followUser(viewer, publicAuthor);
        followUser(viewer, privateAuthor);

        LocalDateTime now = LocalDateTime.now();

        createMemory(
                publicAuthor, "Memória privada",
                PrivacyTypes.PRIVATE, false, now
        );

        createMemory(
                privateAuthor, "Outra memória privada",
                PrivacyTypes.PRIVATE, false, now
        );

        assertThat(findFollowing(viewer.getUuid())).isEmpty();
    }

    @Test
    void shouldExcludeMemoriesFromUnfollowedUsers() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User followed = createUser(PrivacyTypes.PUBLIC);
        User unfollowed = createUser(PrivacyTypes.PUBLIC);

        followUser(viewer, followed);

        LocalDateTime now = LocalDateTime.now();

        Memory followedMemory = createMemory(
                followed, "Memória de seguido",
                PrivacyTypes.PUBLIC, false, now
        );

        createMemory(
                unfollowed, "Memória de não seguido",
                PrivacyTypes.PUBLIC, false, now
        );

        assertThat(findFollowing(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactly(followedMemory.getUuid());
    }

    @Test
    void shouldReturnFollowingMemoriesOrderedByCreatedAtDesc() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User firstAuthor = createUser(PrivacyTypes.PUBLIC);
        User secondAuthor = createUser(PrivacyTypes.PRIVATE);

        followUser(viewer, firstAuthor);
        followUser(viewer, secondAuthor);

        LocalDateTime now = LocalDateTime.now();

        Memory oldest = createMemory(
                firstAuthor, "Memória antiga",
                PrivacyTypes.PUBLIC, false, now.minusDays(3)
        );

        Memory newest = createMemory(
                secondAuthor, "Memória recente",
                PrivacyTypes.PUBLIC, false, now.minusDays(1)
        );

        Memory middle = createMemory(
                firstAuthor, "Memória intermediária",
                PrivacyTypes.PUBLIC, false, now.minusDays(2)
        );

        assertThat(findFollowing(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactly(
                        newest.getUuid(),
                        middle.getUuid(),
                        oldest.getUuid()
                );
    }

    @Test
    void shouldReturnEmptyFollowingFeedWhenUserFollowsNobody() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);

        createMemory(
                author, "Memória pública",
                PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        assertThat(findFollowing(viewer.getUuid())).isEmpty();
    }

    @Test
    void shouldExcludeOwnMemoriesFromFollowingFeed() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User followed = createUser(PrivacyTypes.PUBLIC);

        followUser(viewer, followed);

        LocalDateTime now = LocalDateTime.now();

        createMemory(
                viewer, "Minha memória",
                PrivacyTypes.PUBLIC, false, now
        );

        Memory followedMemory = createMemory(
                followed, "Memória de seguido",
                PrivacyTypes.PUBLIC, false, now
        );

        assertThat(findFollowing(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactly(followedMemory.getUuid());
    }

    @Test
    void shouldNotReturnDuplicateMemoriesInFollowingFeed() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);
        User anotherFollower = createUser(PrivacyTypes.PUBLIC);

        followUser(viewer, author);
        followUser(anotherFollower, author);

        Memory memory = createMemory(
                author, "Memória pública",
                PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        assertThat(findFollowing(viewer.getUuid()))
                .extracting(Memory::getUuid)
                .containsExactly(memory.getUuid());
    }
}