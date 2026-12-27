package com.memoriumm.services;

import com.memoriumm.entities.EmailToken;
import com.memoriumm.entities.User;

import com.memoriumm.enums.EmailTokenType;

import com.memoriumm.exception.InvalidEmailTokenException;
import com.memoriumm.exception.UserNotFoundException;

import com.memoriumm.repositories.EmailTokenRepository;
import com.memoriumm.repositories.UserRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import java.time.Duration;
import java.time.LocalDateTime;

import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailTokenServiceTest {

    @Mock
    private EmailTokenRepository repository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private EmailTokenService service;

    private User createUser() {

        User user = new User();

        user.setUuid(UUID.randomUUID());
        user.setName("Gabriel");
        user.setUsername("gabriel0928");
        user.setEmail("gabriel@gmail.com");

        return user;
    }

    private void mockTokenLookup(
            User user,
            String rawToken,
            EmailTokenType type,
            EmailToken token
    ) {

        String hash = hashToken(rawToken);

        when(repository.findTokenOwnerId(hash, type))
                .thenReturn(Optional.of(user.getUuid()));

        when(userRepository.findUserForUpdate(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(repository.findTokenForUpdate(hash, type))
                .thenReturn(Optional.of(token));
    }

    private String hashToken(String token) {

        try {

            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    token.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException e) {

            throw new AssertionError(e);
        }
    }

    private EmailToken createStoredToken(
            User user,
            String rawToken,
            EmailTokenType type,
            LocalDateTime expiresAt,
            LocalDateTime usedAt
    ) {

        return EmailToken.builder()
                .user(user)
                .tokenHash(hashToken(rawToken))
                .type(type)
                .createdAt(expiresAt.minusHours(1))
                .expiresAt(expiresAt)
                .usedAt(usedAt)
                .build();
    }

    private void assertTokenCreation(
            EmailTokenType type,
            Duration validity
    ) {

        User user = createUser();

        when(userRepository.findUserForUpdate(user.getUuid()))
                .thenReturn(Optional.of(user));

        String rawToken = service.createToken(user, type);

        ArgumentCaptor<EmailToken> captor =
                ArgumentCaptor.forClass(EmailToken.class);

        InOrder order = inOrder(userRepository, repository);

        order.verify(userRepository)
                .findUserForUpdate(user.getUuid());

        order.verify(repository)
                .deleteByUser_UuidAndTypeAndUsedAtIsNull(
                        user.getUuid(),
                        type
                );

        order.verify(repository).save(captor.capture());

        EmailToken savedToken = captor.getValue();

        assertThat(rawToken)
                .isNotBlank()
                .matches("[A-Za-z0-9_-]{43}");

        assertThat(savedToken.getTokenHash())
                .hasSize(64)
                .isEqualTo(hashToken(rawToken))
                .isNotEqualTo(rawToken);

        assertThat(savedToken.getUser()).isSameAs(user);

        assertThat(savedToken.getType()).isEqualTo(type);

        assertThat(savedToken.getCreatedAt()).isNotNull();

        assertThat(savedToken.getExpiresAt())
                .isEqualTo(
                        savedToken.getCreatedAt().plus(validity)
                );

        assertThat(savedToken.getUsedAt()).isNull();
    }

    @Test
    void shouldCreateEmailVerificationToken() {

        assertTokenCreation(
                EmailTokenType.EMAIL_VERIFICATION,
                Duration.ofHours(24)
        );
    }

    @Test
    void shouldCreatePasswordResetToken() {

        assertTokenCreation(
                EmailTokenType.PASSWORD_RESET,
                Duration.ofMinutes(15)
        );
    }

    @Test
    void shouldCreateAccountDeletionToken() {

        assertTokenCreation(
                EmailTokenType.ACCOUNT_DELETION,
                Duration.ofMinutes(15)
        );
    }

    @Test
    void shouldGenerateDifferentTokens() {

        User user = createUser();

        when(userRepository.findUserForUpdate(user.getUuid()))
                .thenReturn(Optional.of(user));

        String firstToken = service.createToken(
                user,
                EmailTokenType.PASSWORD_RESET
        );

        String secondToken = service.createToken(
                user,
                EmailTokenType.PASSWORD_RESET
        );

        assertThat(firstToken)
                .isNotEqualTo(secondToken);

        ArgumentCaptor<EmailToken> captor =
                ArgumentCaptor.forClass(EmailToken.class);

        verify(repository, times(2))
                .save(captor.capture());

        assertThat(captor.getAllValues())
                .extracting(EmailToken::getTokenHash)
                .containsExactly(
                        hashToken(firstToken),
                        hashToken(secondToken)
                );
    }

    @Test
    void shouldThrowWhenCreatingTokenForNonexistentUser() {

        User user = createUser();

        when(userRepository.findUserForUpdate(user.getUuid()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.createToken(
                        user,
                        EmailTokenType.PASSWORD_RESET
                )
        ).isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(repository);
    }

    @Test
    void shouldConsumeValidToken() {

        User user = createUser();

        String rawToken = "valid-token";

        EmailToken token = createStoredToken(
                user,
                rawToken,
                EmailTokenType.PASSWORD_RESET,
                LocalDateTime.now().plusMinutes(15),
                null
        );

        mockTokenLookup(
                user,
                rawToken,
                EmailTokenType.PASSWORD_RESET,
                token
        );

        User result = service.consumeToken(
                rawToken,
                EmailTokenType.PASSWORD_RESET
        );

        assertThat(result).isSameAs(user);

        assertThat(token.getUsedAt()).isNotNull();

        verify(repository).save(token);
    }

    @Test
    void shouldRejectNullToken() {

        assertThatThrownBy(() ->
                service.consumeToken(
                        null,
                        EmailTokenType.PASSWORD_RESET
                )
        ).isInstanceOf(InvalidEmailTokenException.class);

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectBlankToken() {

        assertThatThrownBy(() ->
                service.consumeToken(
                        "   ",
                        EmailTokenType.PASSWORD_RESET
                )
        ).isInstanceOf(InvalidEmailTokenException.class);

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectNonexistentToken() {

        String rawToken = "nonexistent-token";

        when(repository.findTokenOwnerId(
                hashToken(rawToken),
                EmailTokenType.PASSWORD_RESET
        )).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.consumeToken(
                        rawToken,
                        EmailTokenType.PASSWORD_RESET
                )
        ).isInstanceOf(InvalidEmailTokenException.class);

        verify(repository, never())
                .save(any(EmailToken.class));
    }

    @Test
    void shouldRejectTokenWithIncorrectType() {

        String rawToken = "verification-token";

        when(repository.findTokenOwnerId(
                hashToken(rawToken),
                EmailTokenType.PASSWORD_RESET
        )).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.consumeToken(
                        rawToken,
                        EmailTokenType.PASSWORD_RESET
                )
        ).isInstanceOf(InvalidEmailTokenException.class);

        verify(repository, never())
                .save(any(EmailToken.class));
    }

    @Test
    void shouldRejectExpiredToken() {

        User user = createUser();

        String rawToken = "expired-token";

        EmailToken token = createStoredToken(
                user,
                rawToken,
                EmailTokenType.PASSWORD_RESET,
                LocalDateTime.now().minusMinutes(1),
                null
        );

        mockTokenLookup(
                user,
                rawToken,
                EmailTokenType.PASSWORD_RESET,
                token
        );

        assertThatThrownBy(() ->
                service.consumeToken(
                        rawToken,
                        EmailTokenType.PASSWORD_RESET
                )
        ).isInstanceOf(InvalidEmailTokenException.class);

        assertThat(token.getUsedAt()).isNull();

        verify(repository, never())
                .save(any(EmailToken.class));
    }

    @Test
    void shouldRejectAlreadyUsedToken() {

        User user = createUser();

        String rawToken = "used-token";

        LocalDateTime usedAt =
                LocalDateTime.now().minusMinutes(2);

        EmailToken token = createStoredToken(
                user,
                rawToken,
                EmailTokenType.PASSWORD_RESET,
                LocalDateTime.now().plusMinutes(10),
                usedAt
        );

        mockTokenLookup(
                user,
                rawToken,
                EmailTokenType.PASSWORD_RESET,
                token
        );

        assertThatThrownBy(() ->
                service.consumeToken(
                        rawToken,
                        EmailTokenType.PASSWORD_RESET
                )
        ).isInstanceOf(InvalidEmailTokenException.class);

        assertThat(token.getUsedAt())
                .isEqualTo(usedAt);

        verify(repository, never())
                .save(any(EmailToken.class));
    }

    @Test
    void shouldInvalidateSensitiveTokens() {

        User user = createUser();

        UUID userID = user.getUuid();

        when(userRepository.findUserForUpdate(userID))
                .thenReturn(Optional.of(user));

        service.invalidateSensitiveTokens(userID);

        InOrder order = inOrder(userRepository, repository);

        order.verify(userRepository)
                .findUserForUpdate(userID);

        order.verify(repository)
                .deleteByUser_UuidAndTypeAndUsedAtIsNull(
                        userID,
                        EmailTokenType.PASSWORD_RESET
                );

        order.verify(repository)
                .deleteByUser_UuidAndTypeAndUsedAtIsNull(
                        userID,
                        EmailTokenType.ACCOUNT_DELETION
                );

        verify(repository, never())
                .deleteByUser_UuidAndTypeAndUsedAtIsNull(
                        userID,
                        EmailTokenType.EMAIL_VERIFICATION
                );
    }

    @Test
    void shouldThrowWhenInvalidatingTokensForNonexistentUser() {

        UUID userID = UUID.randomUUID();

        when(userRepository.findUserForUpdate(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.invalidateSensitiveTokens(userID)
        ).isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(repository);
    }

    @Test
    void shouldDeleteAllUserTokens() {

        UUID userID = UUID.randomUUID();

        service.deleteAllUserTokens(userID);

        InOrder order = inOrder(repository);

        order.verify(repository)
                .deleteAllByUser_Uuid(userID);

        order.verify(repository).flush();
    }
}