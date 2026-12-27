package com.memoriumm.repositories;

import com.memoriumm.entities.EmailToken;
import com.memoriumm.entities.User;

import com.memoriumm.enums.EmailTokenType;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Testcontainers
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE
)
class EmailTokenRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16");

    @Autowired
    private EmailTokenRepository repository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User createUser(String username) {

        User user = new User();

        user.setName("Test User");
        user.setUsername(username);
        user.setEmail(username + "@gmail.com");
        user.setPassword("Password123#");
        user.setPrivacy(PrivacyTypes.PUBLIC);

        return userRepository.saveAndFlush(user);
    }

    private EmailToken createToken(
            User user,
            String hash,
            EmailTokenType type,
            LocalDateTime expiresAt,
            LocalDateTime usedAt
    ) {

        EmailToken token = EmailToken.builder()
                .user(user)
                .tokenHash(hash)
                .type(type)
                .createdAt(expiresAt.minusHours(1))
                .expiresAt(expiresAt)
                .usedAt(usedAt)
                .build();

        return repository.saveAndFlush(token);
    }

    @Test
    void shouldFindTokenForUpdate() {

        User user = createUser("gabriel");

        String hash = "a".repeat(64);

        createToken(
                user,
                hash,
                EmailTokenType.EMAIL_VERIFICATION,
                LocalDateTime.now().plusHours(1),
                null
        );

        entityManager.clear();

        Optional<EmailToken> result =
                repository.findTokenForUpdate(
                        hash,
                        EmailTokenType.EMAIL_VERIFICATION
                );

        assertThat(result).isPresent();

        EmailToken token = result.get();

        assertThat(token.getTokenHash()).isEqualTo(hash);

        assertThat(token.getUser().getUuid())
                .isEqualTo(user.getUuid());

        assertThat(token.getType())
                .isEqualTo(EmailTokenType.EMAIL_VERIFICATION);

        assertThat(token.getUsedAt()).isNull();
    }

    @Test
    void shouldReturnEmptyWhenTokenDoesNotExist() {

        Optional<EmailToken> result =
                repository.findTokenForUpdate(
                        "a".repeat(64),
                        EmailTokenType.PASSWORD_RESET
                );

        assertThat(result).isEmpty();
    }

    @Test
    void shouldReturnEmptyWhenTokenTypeDoesNotMatch() {

        User user = createUser("gabriel");

        String hash = "a".repeat(64);

        createToken(
                user,
                hash,
                EmailTokenType.EMAIL_VERIFICATION,
                LocalDateTime.now().plusHours(1),
                null
        );

        Optional<EmailToken> result =
                repository.findTokenForUpdate(
                        hash,
                        EmailTokenType.PASSWORD_RESET
                );

        assertThat(result).isEmpty();
    }

    @Test
    void shouldFindUsedToken() {

        User user = createUser("gabriel");

        String hash = "a".repeat(64);

        LocalDateTime now = LocalDateTime.now();

        createToken(
                user,
                hash,
                EmailTokenType.PASSWORD_RESET,
                now.plusMinutes(15),
                now
        );

        entityManager.clear();

        Optional<EmailToken> result =
                repository.findTokenForUpdate(
                        hash,
                        EmailTokenType.PASSWORD_RESET
                );

        assertThat(result).isPresent();

        assertThat(result.get().getUsedAt())
                .isNotNull();
    }

    @Test
    void shouldFindExpiredToken() {

        User user = createUser("gabriel");

        String hash = "a".repeat(64);

        LocalDateTime now = LocalDateTime.now();

        createToken(
                user,
                hash,
                EmailTokenType.PASSWORD_RESET,
                now.minusMinutes(15),
                null
        );

        entityManager.clear();

        Optional<EmailToken> result =
                repository.findTokenForUpdate(
                        hash,
                        EmailTokenType.PASSWORD_RESET
                );

        assertThat(result).isPresent();

        assertThat(result.get().getExpiresAt())
                .isBefore(now);
    }

    @Test
    void shouldDeleteUnusedTokenByUserAndType() {

        User user = createUser("gabriel");

        String hash = "a".repeat(64);

        createToken(
                user,
                hash,
                EmailTokenType.PASSWORD_RESET,
                LocalDateTime.now().plusMinutes(15),
                null
        );

        repository.deleteByUser_UuidAndTypeAndUsedAtIsNull(
                user.getUuid(),
                EmailTokenType.PASSWORD_RESET
        );

        repository.flush();
        entityManager.clear();

        assertThat(
                repository.findTokenForUpdate(
                        hash,
                        EmailTokenType.PASSWORD_RESET
                )
        ).isEmpty();
    }

    @Test
    void shouldPreserveUsedTokenWhenDeletingUnusedTokens() {

        User user = createUser("gabriel");

        String hash = "a".repeat(64);

        LocalDateTime now = LocalDateTime.now();

        createToken(
                user,
                hash,
                EmailTokenType.PASSWORD_RESET,
                now.plusMinutes(15),
                now
        );

        repository.deleteByUser_UuidAndTypeAndUsedAtIsNull(
                user.getUuid(),
                EmailTokenType.PASSWORD_RESET
        );

        repository.flush();
        entityManager.clear();

        assertThat(
                repository.findTokenForUpdate(
                        hash,
                        EmailTokenType.PASSWORD_RESET
                )
        ).isPresent();
    }

    @Test
    void shouldPreserveTokensOfOtherUsers() {

        User first = createUser("gabriel");
        User second = createUser("outroUsuario");

        String firstHash = "a".repeat(64);
        String secondHash = "b".repeat(64);

        LocalDateTime expiration =
                LocalDateTime.now().plusMinutes(15);

        createToken(
                first,
                firstHash,
                EmailTokenType.PASSWORD_RESET,
                expiration,
                null
        );

        createToken(
                second,
                secondHash,
                EmailTokenType.PASSWORD_RESET,
                expiration,
                null
        );

        repository.deleteByUser_UuidAndTypeAndUsedAtIsNull(
                first.getUuid(),
                EmailTokenType.PASSWORD_RESET
        );

        repository.flush();
        entityManager.clear();

        assertThat(
                repository.findTokenForUpdate(
                        firstHash,
                        EmailTokenType.PASSWORD_RESET
                )
        ).isEmpty();

        assertThat(
                repository.findTokenForUpdate(
                        secondHash,
                        EmailTokenType.PASSWORD_RESET
                )
        ).isPresent();
    }

    @Test
    void shouldPreserveTokensOfOtherTypes() {

        User user = createUser("gabriel");

        String resetHash = "a".repeat(64);
        String deletionHash = "b".repeat(64);

        LocalDateTime expiration =
                LocalDateTime.now().plusMinutes(15);

        createToken(
                user,
                resetHash,
                EmailTokenType.PASSWORD_RESET,
                expiration,
                null
        );

        createToken(
                user,
                deletionHash,
                EmailTokenType.ACCOUNT_DELETION,
                expiration,
                null
        );

        repository.deleteByUser_UuidAndTypeAndUsedAtIsNull(
                user.getUuid(),
                EmailTokenType.PASSWORD_RESET
        );

        repository.flush();
        entityManager.clear();

        assertThat(
                repository.findTokenForUpdate(
                        resetHash,
                        EmailTokenType.PASSWORD_RESET
                )
        ).isEmpty();

        assertThat(
                repository.findTokenForUpdate(
                        deletionHash,
                        EmailTokenType.ACCOUNT_DELETION
                )
        ).isPresent();
    }

    @Test
    void shouldDeleteAllUserTokensAndPreserveOtherUsersTokens() {

        User owner = createUser("gabriel");
        User other = createUser("outroUsuario");

        String usedHash = "a".repeat(64);
        String unusedHash = "b".repeat(64);
        String expiredHash = "c".repeat(64);
        String otherHash = "d".repeat(64);

        LocalDateTime now = LocalDateTime.now();

        createToken(
                owner,
                usedHash,
                EmailTokenType.EMAIL_VERIFICATION,
                now.plusMinutes(15),
                now.minusMinutes(1)
        );

        createToken(
                owner,
                unusedHash,
                EmailTokenType.ACCOUNT_DELETION,
                now.plusMinutes(15),
                null
        );

        createToken(
                owner,
                expiredHash,
                EmailTokenType.PASSWORD_RESET,
                now.minusMinutes(15),
                null
        );

        createToken(
                other,
                otherHash,
                EmailTokenType.ACCOUNT_DELETION,
                now.plusMinutes(15),
                null
        );

        repository.deleteAllByUser_Uuid(owner.getUuid());

        repository.flush();
        entityManager.clear();

        assertThat(repository.findTokenForUpdate(
                usedHash,
                EmailTokenType.EMAIL_VERIFICATION
        )).isEmpty();

        assertThat(repository.findTokenForUpdate(
                unusedHash,
                EmailTokenType.ACCOUNT_DELETION
        )).isEmpty();

        assertThat(repository.findTokenForUpdate(
                expiredHash,
                EmailTokenType.PASSWORD_RESET
        )).isEmpty();

        Optional<EmailToken> survivingToken =
                repository.findTokenForUpdate(
                        otherHash,
                        EmailTokenType.ACCOUNT_DELETION
                );

        assertThat(survivingToken).isPresent();

        assertThat(survivingToken.orElseThrow().getUser().getUuid())
                .isEqualTo(other.getUuid());

        assertThat(userRepository.existsById(owner.getUuid())).isTrue();
        assertThat(userRepository.existsById(other.getUuid())).isTrue();
    }
}
