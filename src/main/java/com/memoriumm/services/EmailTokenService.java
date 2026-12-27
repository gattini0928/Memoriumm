package com.memoriumm.services;

import com.memoriumm.entities.EmailToken;
import com.memoriumm.entities.User;
import com.memoriumm.enums.EmailTokenType;
import com.memoriumm.exception.InvalidEmailTokenException;
import com.memoriumm.exception.UserNotFoundException;
import com.memoriumm.repositories.EmailTokenRepository;
import com.memoriumm.repositories.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class EmailTokenService {

    private final EmailTokenRepository repository;
    private final UserRepository userRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    public EmailTokenService(EmailTokenRepository repository,
                             UserRepository userRepository) {
        this.repository = repository;
        this.userRepository = userRepository;
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);
    }

    private String hashToken(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(
                    token.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Erro ao gerar hash do token", e);
        }
    }

    private LocalDateTime calculateExpiration(
            EmailTokenType type,
            LocalDateTime now
    ) {
        return switch (type) {
            case EMAIL_VERIFICATION -> now.plusHours(24);
            case PASSWORD_RESET, ACCOUNT_DELETION -> now.plusMinutes(15);
        };
    }

    @Transactional
    public String createToken(User user, EmailTokenType type) {

        User lockedUser = userRepository.findUserForUpdate(user.getUuid())
                .orElseThrow(UserNotFoundException::new);

        repository.deleteByUser_UuidAndTypeAndUsedAtIsNull(
                lockedUser.getUuid(), type
        );

        String token = generateToken();
        LocalDateTime now = LocalDateTime.now();

        EmailToken emailToken = EmailToken.builder()
                .user(lockedUser)
                .tokenHash(hashToken(token))
                .type(type)
                .createdAt(now)
                .expiresAt(calculateExpiration(type, now))
                .build();

        repository.save(emailToken);

        return token;
    }

    @Transactional
    public User consumeToken(String token, EmailTokenType type) {

        if (token == null || token.isBlank()) {
            throw new InvalidEmailTokenException();
        }

        String tokenHash = hashToken(token);

        UUID userID = repository.findTokenOwnerId(tokenHash, type)
                .orElseThrow(InvalidEmailTokenException::new);

        User user = userRepository.findUserForUpdate(userID)
                .orElseThrow(InvalidEmailTokenException::new);

        EmailToken emailToken = repository.findTokenForUpdate(tokenHash, type)
                .orElseThrow(InvalidEmailTokenException::new);

        LocalDateTime now = LocalDateTime.now();

        if (emailToken.getUsedAt() != null) {
            throw new InvalidEmailTokenException();
        }

        if (!emailToken.getExpiresAt().isAfter(now)) {
            throw new InvalidEmailTokenException();
        }

        emailToken.setUsedAt(now);
        repository.save(emailToken);

        return user;
    }

    @Transactional
    public void invalidateSensitiveTokens(UUID userID) {

        userRepository.findUserForUpdate(userID)
                .orElseThrow(UserNotFoundException::new);

        repository.deleteByUser_UuidAndTypeAndUsedAtIsNull(
                userID,
                EmailTokenType.PASSWORD_RESET
        );

        repository.deleteByUser_UuidAndTypeAndUsedAtIsNull(
                userID,
                EmailTokenType.ACCOUNT_DELETION
        );
    }

    @Transactional
    public void deleteAllUserTokens(UUID userID) {

        repository.deleteAllByUser_Uuid(userID);

        repository.flush();
    }

}
