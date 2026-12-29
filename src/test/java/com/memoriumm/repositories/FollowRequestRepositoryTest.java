package com.memoriumm.repositories;

import com.memoriumm.entities.FollowRequest;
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

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Testcontainers
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class FollowRequestRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @Autowired
    private FollowRequestRepository repository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User createUser(String username) {
        User user = User.builder()
                .name("Maria Silva")
                .email(username + "@gmail.com")
                .username(username)
                .password("Password123#")
                .privacy(PrivacyTypes.PRIVATE)
                .build();
        return userRepository.saveAndFlush(user);
    }

    private FollowRequest createFollowRequest(User requester, User recipient) {
        return repository.saveAndFlush(FollowRequest.builder()
                .requester(requester)
                .recipient(recipient)
                .build());
    }

    private void setCreatedAt(FollowRequest request, LocalDateTime date) {
        entityManager.createQuery("UPDATE FollowRequest f SET f.createdAt = :date WHERE f.uuid = :id")
                .setParameter("date", date)
                .setParameter("id", request.getUuid())
                .executeUpdate();
    }

    private Page<FollowRequest> received(UUID id, int page, int size) {
        return repository.findAllByRecipient_UuidOrderByCreatedAtDescUuidDesc(id, PageRequest.of(page, size));
    }

    @Test
    void shouldReturnTrueWhenFollowRequestExists() {
        User requester = createUser("mariasilva");
        User recipient = createUser("joaosilva");
        createFollowRequest(requester, recipient);
        assertThat(repository.existsByRequester_UuidAndRecipient_Uuid(requester.getUuid(), recipient.getUuid())).isTrue();
    }

    @Test
    void shouldReturnFalseWhenFollowRequestDoesNotExist() {
        assertThat(repository.existsByRequester_UuidAndRecipient_Uuid(UUID.randomUUID(), UUID.randomUUID())).isFalse();
    }

    @Test
    void shouldFindAllReceivedFollowRequests() {
        User requester1 = createUser("mariasilva");
        User requester2 = createUser("joaosilva");
        User recipient = createUser("anasilva");
        User anotherRecipient = createUser("pedrosilva");
        FollowRequest first = createFollowRequest(requester1, recipient);
        FollowRequest second = createFollowRequest(requester2, recipient);
        createFollowRequest(requester1, anotherRecipient);
        Page<FollowRequest> result = received(recipient.getUuid(), 0, 20);
        assertThat(result.getContent()).extracting(FollowRequest::getUuid)
                .containsExactlyInAnyOrder(first.getUuid(), second.getUuid());
        assertThat(result.getTotalElements()).isEqualTo(2);
    }

    @Test
    void shouldReturnEmptyFollowRequests() {
        User recipient = createUser("anasilva");
        Page<FollowRequest> result = received(recipient.getUuid(), 0, 20);
        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getTotalPages()).isZero();
    }

    @Test
    void shouldDeleteFollowRequest() {
        User requester = createUser("mariasilva");
        User recipient = createUser("joaosilva");
        FollowRequest request = createFollowRequest(requester, recipient);
        repository.deleteByRequester_UuidAndRecipient_Uuid(requester.getUuid(), recipient.getUuid());
        repository.flush();
        entityManager.clear();
        assertThat(repository.existsById(request.getUuid())).isFalse();
    }

    @Test
    void shouldFindRequestedIds() {
        User requester = createUser("mariasilva");
        User firstRecipient = createUser("joaosilva");
        User secondRecipient = createUser("anasilva");
        createFollowRequest(requester, firstRecipient);
        createFollowRequest(requester, secondRecipient);
        createFollowRequest(firstRecipient, requester);
        Set<UUID> result = repository.findRequestedIds(requester.getUuid());
        assertThat(result).containsExactlyInAnyOrder(firstRecipient.getUuid(), secondRecipient.getUuid());
    }

    @Test
    void shouldReturnEmptyWhenRequesterHasNoFollowRequests() {
        User user = createUser("mariasilva");
        User anotherUser = createUser("joaosilva");
        createFollowRequest(anotherUser, user);
        assertThat(repository.findRequestedIds(user.getUuid())).isEmpty();
    }

    @Test
    void shouldPaginateReceivedFollowRequestsInDescendingDateOrder() {
        User recipient = createUser("anasilva");
        FollowRequest oldest = createFollowRequest(createUser("mariasilva"), recipient);
        FollowRequest newest = createFollowRequest(createUser("joaosilva"), recipient);
        FollowRequest middle = createFollowRequest(createUser("pedrosilva"), recipient);
        LocalDateTime date = LocalDateTime.of(2026, 1, 1, 12, 0);
        setCreatedAt(oldest, date);
        setCreatedAt(middle, date.plusDays(1));
        setCreatedAt(newest, date.plusDays(2));
        entityManager.clear();
        Page<FollowRequest> first = received(recipient.getUuid(), 0, 2);
        Page<FollowRequest> second = received(recipient.getUuid(), 1, 2);
        assertThat(first.getContent()).extracting(FollowRequest::getUuid).containsExactly(newest.getUuid(), middle.getUuid());
        assertThat(first.getTotalElements()).isEqualTo(3);
        assertThat(first.getTotalPages()).isEqualTo(2);
        assertThat(first.getNumber()).isZero();
        assertThat(first.getSize()).isEqualTo(2);
        assertThat(first.hasNext()).isTrue();
        assertThat(second.getContent()).extracting(FollowRequest::getUuid).containsExactly(oldest.getUuid());
        assertThat(second.getNumber()).isEqualTo(1);
        assertThat(second.isLast()).isTrue();
        Page<FollowRequest> beyond = received(recipient.getUuid(), 2, 2);
        assertThat(beyond.getContent()).isEmpty();
        assertThat(beyond.getTotalElements()).isEqualTo(3);
    }

    @Test
    void shouldOrderByUuidDescendingWhenCreatedAtIsEqual() {
        User recipient = createUser("anasilva");
        FollowRequest first = createFollowRequest(createUser("mariasilva"), recipient);
        FollowRequest second = createFollowRequest(createUser("joaosilva"), recipient);
        LocalDateTime date = LocalDateTime.of(2026, 1, 1, 12, 0);
        setCreatedAt(first, date);
        setCreatedAt(second, date);
        entityManager.clear();
        List<UUID> expected = List.of(first.getUuid(), second.getUuid()).stream()
                .sorted(Comparator.comparing(UUID::toString).reversed())
                .toList();
        assertThat(received(recipient.getUuid(), 0, 20).getContent())
                .extracting(FollowRequest::getUuid).containsExactlyElementsOf(expected);
    }
}
