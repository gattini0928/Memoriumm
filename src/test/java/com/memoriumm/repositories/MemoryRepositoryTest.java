package com.memoriumm.repositories;

import com.memoriumm.entities.Comment;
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
import org.springframework.data.domain.Pageable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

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

    private List<UUID> findForYou(UUID viewerID) {
        flushAndClear();

        return repository.findForYouRanking(
                viewerID,
                PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC,
                1, 3, 2, 5,
                PageRequest.of(0, 10)
        );
    }

    private List<Memory> findFollowing(UUID viewerID) {
        flushAndClear();

        return repository
                .findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDescUuidDesc(
                        PrivacyTypes.PUBLIC,
                        viewerID,
                        PageRequest.of(0, 10)
                ).getContent();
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
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(
                        user.getUuid(),
                        PageRequest.of(0, 10)
                ).getContent()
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
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(
                        user.getUuid(),
                        PageRequest.of(0, 10)
                ).getContent()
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
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(
                        user.getUuid(),
                        PageRequest.of(0, 10)
                ).getContent()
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
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(
                        user.getUuid(),
                        PageRequest.of(0, 10)
                ).getContent()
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
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(
                        user.getUuid(),
                        PageRequest.of(0, 10)
                ).getContent()
        ).isEmpty();
    }

    @Test
    void shouldReturnEmptyPinnedListWhenUserDoesNotExist() {
        assertThat(
                repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(
                        UUID.randomUUID(),
                        PageRequest.of(0, 10)
                ).getContent()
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

    private void assertPage(
            Page<Memory> page,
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
                .extracting(Memory::getUuid)
                .containsExactly(expectedIds);
    }

    private void assertThreeMemoriesAcrossPages(
            Function<Pageable, Page<Memory>> query,
            Memory newest,
            Memory firstTie,
            Memory secondTie
    ) {
        List<UUID> tieIds = List.of(firstTie.getUuid(), secondTie.getUuid())
                .stream()
                .sorted(Comparator.comparing(UUID::toString).reversed())
                .toList();

        assertPage(
                query.apply(PageRequest.of(0, 2)),
                0, 2, 3,
                newest.getUuid(), tieIds.getFirst()
        );

        assertPage(
                query.apply(PageRequest.of(1, 2)),
                1, 2, 3,
                tieIds.getLast()
        );

        assertPage(query.apply(PageRequest.of(2, 2)), 2, 2, 3);
    }

    private void favoriteMemories(User user, Memory... memories) {
        user.getFavorites().addAll(List.of(memories));
        userRepository.saveAndFlush(user);
    }

    private void createComment(User author, Memory memory) {
        Comment comment = new Comment();
        comment.setUser(author);
        comment.setMemory(memory);
        comment.setText("Uma memória especial!");
        comment.setCreatedAt(LocalDateTime.now());

        entityManager.persist(comment);
    }

    @Test
    void shouldPaginateOwnMemoriesOrderedByCreatedAtAndUuidDesc() {
        User owner = createUser(PrivacyTypes.PRIVATE);
        User other = createUser(PrivacyTypes.PUBLIC);

        LocalDateTime time = LocalDateTime.now().withNano(0);

        Memory firstTie = createMemory(
                owner, "Primeira", PrivacyTypes.PRIVATE, true, time.minusDays(1)
        );

        Memory secondTie = createMemory(
                owner, "Segunda", PrivacyTypes.PUBLIC, false, time.minusDays(1)
        );

        Memory newest = createMemory(
                owner, "Recente", PrivacyTypes.PUBLIC, false, time
        );

        createMemory(other, "Outra memória", PrivacyTypes.PUBLIC, true, time);

        flushAndClear();

        assertThreeMemoriesAcrossPages(
                pageable -> repository.findAllByUser_UuidOrderByCreatedAtDescUuidDesc(
                        owner.getUuid(), pageable
                ),
                newest, firstTie, secondTie
        );
    }

    @Test
    void shouldReturnEmptyOwnMemoryPageWhenUserHasNoMemories() {
        User owner = createUser(PrivacyTypes.PUBLIC);

        flushAndClear();

        assertPage(
                repository.findAllByUser_UuidOrderByCreatedAtDescUuidDesc(
                        owner.getUuid(), PageRequest.of(0, 10)
                ),
                0, 10, 0
        );
    }

    @Test
    void shouldReturnEmptyOwnMemoryPageWhenUserDoesNotExist() {
        assertPage(
                repository.findAllByUser_UuidOrderByCreatedAtDescUuidDesc(
                        UUID.randomUUID(), PageRequest.of(0, 10)
                ),
                0, 10, 0
        );
    }

    @Test
    void shouldPaginateOnlyPinnedMemoriesOrderedByCreatedAtAndUuidDesc() {
        User owner = createUser(PrivacyTypes.PRIVATE);
        User other = createUser(PrivacyTypes.PUBLIC);

        LocalDateTime time = LocalDateTime.now().withNano(0);

        Memory firstTie = createMemory(
                owner, "Primeira", PrivacyTypes.PRIVATE, true, time.minusDays(1)
        );

        Memory secondTie = createMemory(
                owner, "Segunda", PrivacyTypes.PUBLIC, true, time.minusDays(1)
        );

        Memory newest = createMemory(
                owner, "Recente", PrivacyTypes.PUBLIC, true, time
        );

        createMemory(owner, "Não fixada", PrivacyTypes.PUBLIC, false, time);
        createMemory(other, "Outra fixada", PrivacyTypes.PUBLIC, true, time);

        flushAndClear();

        assertThreeMemoriesAcrossPages(
                pageable -> repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(
                        owner.getUuid(), pageable
                ),
                newest, firstTie, secondTie
        );
    }

    @Test
    void shouldRankForYouMemoriesByEngagementAndFollowingBonus() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);
        User followed = createUser(PrivacyTypes.PUBLIC);
        User anotherUser = createUser(PrivacyTypes.PUBLIC);

        followUser(viewer, followed);

        LocalDateTime time = LocalDateTime.now().withNano(0);

        Memory combined = createMemory(
                author, "Curtida, hype e comentário", PrivacyTypes.PUBLIC, false, time.minusDays(9)
        );

        Memory followedMemory = createMemory(
                followed, "Memória de seguido", PrivacyTypes.PUBLIC, false, time.minusDays(8)
        );

        Memory hypeAndComment = createMemory(
                author, "Hype e comentário", PrivacyTypes.PUBLIC, false, time.minusDays(7)
        );

        Memory threeLikes = createMemory(
                author, "Três curtidas", PrivacyTypes.PUBLIC, false, time.minusDays(6)
        );

        Memory hyped = createMemory(
                author, "Um hype", PrivacyTypes.PUBLIC, false, time.minusDays(5)
        );

        Memory twoLikes = createMemory(
                author, "Duas curtidas", PrivacyTypes.PUBLIC, false, time.minusDays(4)
        );

        Memory commented = createMemory(
                author, "Um comentário", PrivacyTypes.PUBLIC, false, time.minusDays(3)
        );

        Memory liked = createMemory(
                author, "Uma curtida", PrivacyTypes.PUBLIC, false, time.minusDays(2)
        );

        Memory unengaged = createMemory(
                author, "Sem interações", PrivacyTypes.PUBLIC, false, time
        );

        combined.getLikes().add(viewer);
        combined.getAutumnHypes().add(viewer);
        createComment(viewer, combined);

        hypeAndComment.getAutumnHypes().add(viewer);
        createComment(viewer, hypeAndComment);

        threeLikes.getLikes().addAll(List.of(viewer, author, anotherUser));
        hyped.getAutumnHypes().add(viewer);
        twoLikes.getLikes().addAll(List.of(viewer, anotherUser));
        createComment(viewer, commented);
        liked.getLikes().add(viewer);

        flushAndClear();

        assertThat(repository.findForYouRanking(
                viewer.getUuid(), PrivacyTypes.PUBLIC, PrivacyTypes.PUBLIC,
                1, 3, 2, 5, PageRequest.of(0, 4)
        )).containsExactly(
                combined.getUuid(),
                hypeAndComment.getUuid(),
                followedMemory.getUuid(),
                hyped.getUuid()
        );

        assertThat(repository.findForYouRanking(
                viewer.getUuid(), PrivacyTypes.PUBLIC, PrivacyTypes.PUBLIC,
                1, 3, 2, 5, PageRequest.of(1, 4)
        )).containsExactly(
                threeLikes.getUuid(),
                commented.getUuid(),
                twoLikes.getUuid(),
                liked.getUuid()
        );

        assertThat(repository.findForYouRanking(
                viewer.getUuid(), PrivacyTypes.PUBLIC, PrivacyTypes.PUBLIC,
                1, 3, 2, 5, PageRequest.of(2, 4)
        )).containsExactly(
                unengaged.getUuid()
        );
    }

    @Test
    void shouldPaginateForYouMemoriesWithStableTieBreakerAndPrivacyFiltering() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User publicAuthor = createUser(PrivacyTypes.PUBLIC);
        User hiddenAuthor = createUser(PrivacyTypes.PRIVATE);

        LocalDateTime time = LocalDateTime.now().withNano(0);

        Memory firstTie = createMemory(
                publicAuthor, "Primeira", PrivacyTypes.PUBLIC, false, time.minusDays(1)
        );

        Memory secondTie = createMemory(
                publicAuthor, "Segunda", PrivacyTypes.PUBLIC, true, time.minusDays(1)
        );

        Memory newest = createMemory(
                viewer, "Recente", PrivacyTypes.PUBLIC, false, time
        );

        createMemory(publicAuthor, "Privada", PrivacyTypes.PRIVATE, false, time);
        createMemory(hiddenAuthor, "Inacessível", PrivacyTypes.PUBLIC, false, time);
        createMemory(viewer, "Minha privada", PrivacyTypes.PRIVATE, false, time);

        flushAndClear();

        List<UUID> ties = List.of(firstTie.getUuid(), secondTie.getUuid()).stream()
                .sorted(Comparator.comparing(UUID::toString).reversed())
                .toList();

        assertThat(repository.findForYouRanking(
                viewer.getUuid(), PrivacyTypes.PUBLIC, PrivacyTypes.PUBLIC,
                1, 3, 2, 5, PageRequest.of(0, 2)
        )).containsExactly(newest.getUuid(), ties.getFirst());
        assertThat(repository.findForYouRanking(
                viewer.getUuid(), PrivacyTypes.PUBLIC, PrivacyTypes.PUBLIC,
                1, 3, 2, 5, PageRequest.of(1, 2)
        )).containsExactly(ties.getLast());
        assertThat(repository.findForYouRanking(
                viewer.getUuid(), PrivacyTypes.PUBLIC, PrivacyTypes.PUBLIC,
                1, 3, 2, 5, PageRequest.of(2, 2)
        )).isEmpty();
    }

    @Test
    void shouldPaginateFollowingFeedWithStableTieBreakerAndVisibilityFiltering() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PRIVATE);
        User other = createUser(PrivacyTypes.PUBLIC);

        followUser(viewer, author);

        LocalDateTime time = LocalDateTime.now().withNano(0);

        Memory firstTie = createMemory(
                author, "Primeira", PrivacyTypes.PUBLIC, false, time.minusDays(1)
        );

        Memory secondTie = createMemory(
                author, "Segunda", PrivacyTypes.PUBLIC, true, time.minusDays(1)
        );

        Memory newest = createMemory(
                author, "Recente", PrivacyTypes.PUBLIC, false, time
        );

        createMemory(author, "Privada", PrivacyTypes.PRIVATE, false, time);
        createMemory(other, "Não seguido", PrivacyTypes.PUBLIC, false, time);
        createMemory(viewer, "Minha memória", PrivacyTypes.PUBLIC, false, time);

        flushAndClear();

        assertThreeMemoriesAcrossPages(
                pageable -> repository.findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDescUuidDesc(
                        PrivacyTypes.PUBLIC, viewer.getUuid(), pageable
                ),
                newest, firstTie, secondTie
        );
    }

    @Test
    void shouldReturnPublicAndPrivateProfileMemoriesToTheirOwner() {
        User owner = createUser(PrivacyTypes.PRIVATE);
        User other = createUser(PrivacyTypes.PUBLIC);

        LocalDateTime time = LocalDateTime.now().withNano(0);

        Memory publicMemory = createMemory(
                owner, "Pública", PrivacyTypes.PUBLIC, false, time.minusDays(1)
        );

        Memory privateMemory = createMemory(
                owner, "Privada", PrivacyTypes.PRIVATE, false, time
        );

        createMemory(other, "Outra memória", PrivacyTypes.PUBLIC, false, time);

        flushAndClear();

        assertPage(
                repository.findVisibleProfileMemories(
                        owner.getUuid(), owner.getUuid(), PrivacyTypes.PUBLIC,
                        PageRequest.of(0, 10)
                ),
                0, 10, 2, privateMemory.getUuid(), publicMemory.getUuid()
        );
    }

    @Test
    void shouldReturnOnlyPublicMemoriesOnPublicProfileForAnotherUser() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);

        LocalDateTime time = LocalDateTime.now().withNano(0);

        Memory publicMemory = createMemory(
                author, "Pública", PrivacyTypes.PUBLIC, false, time.minusDays(1)
        );

        createMemory(author, "Privada", PrivacyTypes.PRIVATE, true, time);
        createMemory(viewer, "Outra memória", PrivacyTypes.PUBLIC, false, time);

        flushAndClear();

        assertPage(
                repository.findVisibleProfileMemories(
                        author.getUuid(), viewer.getUuid(), PrivacyTypes.PUBLIC,
                        PageRequest.of(0, 10)
                ),
                0, 10, 1, publicMemory.getUuid()
        );
    }

    @Test
    void shouldReturnEmptyProfilePageWhenPrivateAuthorIsNotFollowed() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PRIVATE);

        LocalDateTime time = LocalDateTime.now().withNano(0);

        createMemory(author, "Pública", PrivacyTypes.PUBLIC, false, time);
        createMemory(author, "Privada", PrivacyTypes.PRIVATE, false, time);

        followUser(author, viewer);

        flushAndClear();

        assertPage(
                repository.findVisibleProfileMemories(
                        author.getUuid(), viewer.getUuid(), PrivacyTypes.PUBLIC,
                        PageRequest.of(0, 10)
                ),
                0, 10, 0
        );
    }

    @Test
    void shouldPaginateVisibleProfileMemoriesOfFollowedPrivateAuthor() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PRIVATE);
        User other = createUser(PrivacyTypes.PUBLIC);

        followUser(viewer, author);

        LocalDateTime time = LocalDateTime.now().withNano(0);

        Memory firstTie = createMemory(
                author, "Primeira", PrivacyTypes.PUBLIC, false, time.minusDays(1)
        );

        Memory secondTie = createMemory(
                author, "Segunda", PrivacyTypes.PUBLIC, true, time.minusDays(1)
        );

        Memory newest = createMemory(
                author, "Recente", PrivacyTypes.PUBLIC, false, time
        );

        createMemory(author, "Privada", PrivacyTypes.PRIVATE, false, time);
        createMemory(other, "Outra memória", PrivacyTypes.PUBLIC, false, time);

        flushAndClear();

        assertThreeMemoriesAcrossPages(
                pageable -> repository.findVisibleProfileMemories(
                        author.getUuid(), viewer.getUuid(), PrivacyTypes.PUBLIC, pageable
                ),
                newest, firstTie, secondTie
        );
    }

    @Test
    void shouldReturnEmptyProfilePageWhenAuthorDoesNotExist() {
        User viewer = createUser(PrivacyTypes.PUBLIC);

        flushAndClear();

        assertPage(
                repository.findVisibleProfileMemories(
                        UUID.randomUUID(), viewer.getUuid(), PrivacyTypes.PUBLIC,
                        PageRequest.of(0, 10)
                ),
                0, 10, 0
        );
    }

    @Test
    void shouldReturnEmptyFavoritePageWhenUserHasNoFavorites() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User other = createUser(PrivacyTypes.PUBLIC);

        Memory memory = createMemory(
                other, "Pública", PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        favoriteMemories(other, memory);

        flushAndClear();

        assertPage(
                repository.findVisibleFavoriteMemories(
                        viewer.getUuid(), PrivacyTypes.PUBLIC, PageRequest.of(0, 10)
                ),
                0, 10, 0
        );
    }

    @Test
    void shouldPaginateOnlyAccessibleFavoritesBelongingToViewer() {
        User viewer = createUser(PrivacyTypes.PRIVATE);
        User publicAuthor = createUser(PrivacyTypes.PUBLIC);
        User followedAuthor = createUser(PrivacyTypes.PRIVATE);
        User unfollowedAuthor = createUser(PrivacyTypes.PRIVATE);

        followUser(viewer, followedAuthor);

        LocalDateTime time = LocalDateTime.now().withNano(0);

        Memory firstTie = createMemory(
                publicAuthor, "Favorita pública", PrivacyTypes.PUBLIC, false, time.minusDays(1)
        );

        Memory secondTie = createMemory(
                followedAuthor, "Favorita de seguido", PrivacyTypes.PUBLIC, true, time.minusDays(1)
        );

        Memory newest = createMemory(
                viewer, "Minha favorita privada", PrivacyTypes.PRIVATE, false, time
        );

        Memory privateMemory = createMemory(
                publicAuthor, "Privada", PrivacyTypes.PRIVATE, false, time
        );

        Memory privateFollowedMemory = createMemory(
                followedAuthor, "Privada de seguido", PrivacyTypes.PRIVATE, false, time
        );

        Memory inaccessibleMemory = createMemory(
                unfollowedAuthor, "Inacessível", PrivacyTypes.PUBLIC, false, time
        );

        Memory notFavorited = createMemory(
                publicAuthor, "Não favoritada pelo viewer", PrivacyTypes.PUBLIC, false, time
        );

        favoriteMemories(
                viewer, firstTie, secondTie, newest,
                privateMemory, privateFollowedMemory, inaccessibleMemory
        );

        favoriteMemories(publicAuthor, firstTie, notFavorited);

        flushAndClear();

        assertThreeMemoriesAcrossPages(
                pageable -> repository.findVisibleFavoriteMemories(
                        viewer.getUuid(), PrivacyTypes.PUBLIC, pageable
                ),
                newest, firstTie, secondTie
        );
    }

    @Test
    void shouldExcludeFavoriteWhenViewerLosesAccessToPrivateProfile() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PRIVATE);

        followUser(viewer, author);

        Memory memory = createMemory(
                author, "Favorita", PrivacyTypes.PUBLIC, false, LocalDateTime.now()
        );

        favoriteMemories(viewer, memory);

        flushAndClear();

        assertPage(
                repository.findVisibleFavoriteMemories(
                        viewer.getUuid(), PrivacyTypes.PUBLIC, PageRequest.of(0, 10)
                ),
                0, 10, 1, memory.getUuid()
        );

        User managedViewer = userRepository.findById(viewer.getUuid()).orElseThrow();
        User managedAuthor = userRepository.findById(author.getUuid()).orElseThrow();

        managedAuthor.getFollowers().remove(managedViewer);
        managedViewer.getFollowing().remove(managedAuthor);

        userRepository.saveAndFlush(managedAuthor);

        flushAndClear();

        assertPage(
                repository.findVisibleFavoriteMemories(
                        viewer.getUuid(), PrivacyTypes.PUBLIC, PageRequest.of(0, 10)
                ),
                0, 10, 0
        );
    }

    @Test
    void shouldRevalidateRankedMemoriesAfterPrivacyChanges() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);
        User other = createUser(PrivacyTypes.PUBLIC);
        LocalDateTime now = LocalDateTime.now();
        Memory hidden = createMemory(author, "Hidden", PrivacyTypes.PUBLIC, false, now);
        Memory visible = createMemory(other, "Visible", PrivacyTypes.PUBLIC, false, now);
        List<UUID> ranking = findForYou(viewer.getUuid());
        assertThat(ranking).containsExactlyInAnyOrder(hidden.getUuid(), visible.getUuid());

        User managedAuthor = userRepository.findById(author.getUuid()).orElseThrow();
        managedAuthor.setPrivacy(PrivacyTypes.PRIVATE);
        userRepository.saveAndFlush(managedAuthor);
        flushAndClear();

        assertThat(repository.findVisibleRankedMemories(
                ranking, viewer.getUuid(), PrivacyTypes.PUBLIC, PrivacyTypes.PUBLIC
        )).extracting(Memory::getUuid).containsExactly(visible.getUuid());
    }

    @Test
    void shouldExcludePrivateAndMissingRankedMemories() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);
        LocalDateTime now = LocalDateTime.now();
        Memory visible = createMemory(author, "Visible", PrivacyTypes.PUBLIC, false, now);
        Memory hidden = createMemory(author, "Hidden", PrivacyTypes.PUBLIC, false, now);
        List<UUID> ranking = findForYou(viewer.getUuid());
        assertThat(ranking).containsExactlyInAnyOrder(visible.getUuid(), hidden.getUuid());
        Memory managed = repository.findById(hidden.getUuid()).orElseThrow();
        managed.setVisibility(PrivacyTypes.PRIVATE);
        repository.saveAndFlush(managed);
        flushAndClear();

        assertThat(repository.findVisibleRankedMemories(
                List.of(visible.getUuid(), hidden.getUuid(), UUID.randomUUID()),
                viewer.getUuid(), PrivacyTypes.PUBLIC, PrivacyTypes.PUBLIC
        )).extracting(Memory::getUuid).containsExactly(visible.getUuid());
    }

    @Test
    void shouldApplyCustomRankingWeights() {
        User viewer = createUser(PrivacyTypes.PUBLIC);
        User author = createUser(PrivacyTypes.PUBLIC);
        LocalDateTime now = LocalDateTime.now();
        Memory liked = createMemory(author, "Liked", PrivacyTypes.PUBLIC, false, now.minusDays(1));
        Memory hyped = createMemory(author, "Hyped", PrivacyTypes.PUBLIC, false, now);
        liked.getLikes().add(viewer);
        hyped.getAutumnHypes().add(viewer);
        flushAndClear();

        assertThat(repository.findForYouRanking(
                viewer.getUuid(), PrivacyTypes.PUBLIC, PrivacyTypes.PUBLIC,
                10, 1, 0, 0, PageRequest.of(0, 10)
        )).containsExactly(liked.getUuid(), hyped.getUuid());
    }
}
