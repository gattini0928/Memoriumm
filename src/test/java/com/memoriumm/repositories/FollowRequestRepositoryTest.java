package com.memoriumm.repositories;

import com.memoriumm.entities.FollowRequest;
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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Testcontainers
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE
)
class FollowRequestRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16");

    @Autowired
    private FollowRequestRepository repository;

    @Autowired
    private UserRepository userRepository;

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

    private User createFollowStatusUser() {

        String suffix = UUID.randomUUID()
                .toString().substring(0, 8);

        User user = new User();

        user.setName("Usuario Teste");
        user.setUsername("user_" + suffix);
        user.setEmail("user_" + suffix + "@email.com");
        user.setPassword("Password123!");
        user.setPrivacy(PrivacyTypes.PRIVATE);

        return userRepository.saveAndFlush(user);
    }

    private FollowRequest createFollowRequest(
            User requester,
            User recipient
    ) {

        FollowRequest request = FollowRequest.builder()
                .requester(requester)
                .recipient(recipient)
                .build();

        return repository.saveAndFlush(request);
    }

    @Test
    void shouldReturnTrueWhenFollowRequestExists() {

        User requester = createUser("mariasilva");
        User recipient = createUser("joaosilva");

        createFollowRequest(requester, recipient);

        boolean exists = repository
                .existsByRequester_UuidAndRecipient_Uuid(
                        requester.getUuid(),
                        recipient.getUuid()
                );

        assertThat(exists).isTrue();
    }

    @Test
    void shouldReturnFalseWhenFollowRequestDoesNotExist() {

        boolean exists = repository
                .existsByRequester_UuidAndRecipient_Uuid(
                        UUID.randomUUID(),
                        UUID.randomUUID()
                );

        assertThat(exists).isFalse();
    }

    @Test
    void shouldFindAllReceivedFollowRequests() {

        User requester1 = createUser("mariasilva");
        User requester2 = createUser("joaosilva");
        User recipient = createUser("anasilva");
        User anotherRecipient = createUser("pedrosilva");

        FollowRequest request1 =
                createFollowRequest(requester1, recipient);

        FollowRequest request2 =
                createFollowRequest(requester2, recipient);

        createFollowRequest(requester1, anotherRecipient);

        assertThat(repository.findAllByRecipient_Uuid(
                recipient.getUuid()
        ))
                .extracting(FollowRequest::getUuid)
                .containsExactlyInAnyOrder(
                        request1.getUuid(),
                        request2.getUuid()
                );
    }

    @Test
    void shouldReturnEmptyFollowRequests() {

        User recipient = createUser("anasilva");

        assertThat(repository.findAllByRecipient_Uuid(
                recipient.getUuid()
        )).isEmpty();
    }

    @Test
    void shouldDeleteFollowRequest() {

        User requester = createUser("mariasilva");
        User recipient = createUser("joaosilva");

        FollowRequest request =
                createFollowRequest(requester, recipient);

        repository.deleteByRequester_UuidAndRecipient_Uuid(
                requester.getUuid(),
                recipient.getUuid()
        );

        repository.flush();

        assertThat(repository.existsById(request.getUuid()))
                .isFalse();
    }

    @Test
    void shouldFindAllFollowRequestsByRequesterUuid() {

        User requester = createFollowStatusUser();
        User firstRecipient = createFollowStatusUser();
        User secondRecipient = createFollowStatusUser();

        FollowRequest firstRequest = FollowRequest.builder()
                .requester(requester)
                .recipient(firstRecipient)
                .build();

        FollowRequest secondRequest = FollowRequest.builder()
                .requester(requester)
                .recipient(secondRecipient)
                .build();

        FollowRequest receivedRequest = FollowRequest.builder()
                .requester(firstRecipient)
                .recipient(requester)
                .build();

        repository.saveAllAndFlush(
                List.of(firstRequest, secondRequest, receivedRequest)
        );

        List<FollowRequest> result =
                repository.findAllByRequester_Uuid(requester.getUuid());

        assertThat(result).hasSize(2);

        assertThat(result)
                .extracting(request -> request.getRecipient().getUuid())
                .containsExactlyInAnyOrder(
                        firstRecipient.getUuid(),
                        secondRecipient.getUuid()
                );
    }

    @Test
    void shouldReturnEmptyWhenRequesterHasNoFollowRequests() {

        User user = createFollowStatusUser();

        List<FollowRequest> result =
                repository.findAllByRequester_Uuid(user.getUuid());

        assertThat(result).isEmpty();
    }

}