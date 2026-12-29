package com.memoriumm.repositories;

import com.memoriumm.entities.Comment;
import com.memoriumm.entities.Memory;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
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

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Testcontainers
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class CommentRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @Autowired
    private CommentRepository repository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MemoryRepository memoryRepository;

    @Autowired
    private EntityManager entityManager;

    private User user;
    private Memory memory;
    private static final LocalDateTime DATE = LocalDateTime.of(2026, 1, 1, 12, 0);

    @BeforeEach
    void setUp() {
        user = new User();
        user.setName("Test User");
        user.setUsername("commentuser");
        user.setEmail("commentuser@example.com");
        user.setPassword("Password123#");
        user.setPrivacy(PrivacyTypes.PUBLIC);
        user = userRepository.saveAndFlush(user);
        memory = createMemory("Test memory");
    }

    private Memory createMemory(String title) {
        Memory result = new Memory();
        result.setUser(user);
        result.setTitle(title);
        result.setDescription("Test description");
        result.setPhoto("memories/" + UUID.randomUUID() + ".jpg");
        result.setVisibility(PrivacyTypes.PUBLIC);
        return memoryRepository.saveAndFlush(result);
    }

    private UUID createComment(Memory target, String text, LocalDateTime date) {
        Comment comment = new Comment();
        comment.setUser(target.getUser());
        comment.setMemory(target);
        comment.setText(text);
        comment.setCreatedAt(date);
        UUID id = repository.saveAndFlush(comment).getUuid();
        entityManager.createQuery("UPDATE Comment c SET c.createdAt = :date WHERE c.uuid = :id")
                .setParameter("date", date)
                .setParameter("id", id)
                .executeUpdate();
        return id;
    }

    private Page<Comment> findComments(UUID memoryID, int page, int size) {
        entityManager.flush();
        entityManager.clear();
        return repository.findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(
                memoryID, PageRequest.of(page, size));
    }

    @Test
    void shouldReturnOnlyCommentsFromRequestedMemory() {
        Memory other = createMemory("Other memory");
        UUID first = createComment(memory, "First", DATE);
        createComment(other, "Other", DATE);
        UUID second = createComment(memory, "Second", DATE.plusMinutes(1));

        Page<Comment> result = findComments(memory.getUuid(), 0, 20);

        assertThat(result.getContent()).extracting(Comment::getUuid)
                .containsExactly(first, second);
        assertThat(result.getTotalElements()).isEqualTo(2);
    }

    @Test
    void shouldOrderCommentsByCreatedAtAscending() {
        UUID latest = createComment(memory, "Latest", DATE.plusHours(2));
        UUID earliest = createComment(memory, "Earliest", DATE);
        UUID middle = createComment(memory, "Middle", DATE.plusHours(1));

        assertThat(findComments(memory.getUuid(), 0, 20).getContent())
                .extracting(Comment::getUuid)
                .containsExactly(earliest, middle, latest);
    }

    @Test
    void shouldOrderByUuidWhenCreationDatesAreEqual() {
        UUID first = createComment(memory, "First", DATE);
        UUID second = createComment(memory, "Second", DATE);
        UUID third = createComment(memory, "Third", DATE);
        List<UUID> expected = List.of(first, second, third).stream()
                .sorted(Comparator.comparing(UUID::toString)).toList();

        assertThat(findComments(memory.getUuid(), 0, 20).getContent())
                .extracting(Comment::getUuid)
                .containsExactlyElementsOf(expected);
    }

    @Test
    void shouldPaginateCommentsAndReturnCorrectMetadata() {
        UUID first = createComment(memory, "First", DATE);
        UUID second = createComment(memory, "Second", DATE.plusMinutes(1));
        UUID third = createComment(memory, "Third", DATE.plusMinutes(2));
        UUID memoryID = memory.getUuid();

        Page<Comment> firstPage = findComments(memoryID, 0, 2);
        Page<Comment> secondPage = findComments(memoryID, 1, 2);

        assertThat(firstPage.getContent()).extracting(Comment::getUuid)
                .containsExactly(first, second);
        assertThat(firstPage.getNumber()).isZero();
        assertThat(firstPage.getSize()).isEqualTo(2);
        assertThat(firstPage.getTotalElements()).isEqualTo(3);
        assertThat(firstPage.getTotalPages()).isEqualTo(2);
        assertThat(firstPage.hasNext()).isTrue();
        assertThat(secondPage.getContent()).extracting(Comment::getUuid)
                .containsExactly(third);
        assertThat(secondPage.getNumber()).isEqualTo(1);
        assertThat(secondPage.getTotalElements()).isEqualTo(3);
        assertThat(secondPage.getTotalPages()).isEqualTo(2);
        assertThat(secondPage.isLast()).isTrue();
    }

    @Test
    void shouldReturnEmptyPageWhenMemoryHasNoComments() {
        Page<Comment> result = findComments(memory.getUuid(), 0, 20);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getTotalPages()).isZero();
        assertThat(result.hasNext()).isFalse();
    }

    @Test
    void shouldReturnEmptyPageWhenPageIsBeyondLastPage() {
        createComment(memory, "First", DATE);

        Page<Comment> result = findComments(memory.getUuid(), 1, 20);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.hasNext()).isFalse();
    }
}
