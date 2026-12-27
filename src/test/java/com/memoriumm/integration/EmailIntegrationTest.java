package com.memoriumm.integration;

import com.memoriumm.entities.User;
import com.memoriumm.enums.EmailTokenType;
import com.memoriumm.repositories.UserRepository;
import com.memoriumm.services.EmailService;
import com.memoriumm.services.S3Service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.multipart.MultipartFile;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "app.frontend-url=https://memoriumm.example")
@AutoConfigureMockMvc
@Testcontainers
class EmailIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16");

    @Autowired
    private MockMvcTester mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private EmailService emailService;

    @MockitoBean
    private S3Service s3Service;

    private static final String FRONTEND = "https://memoriumm.example";
    private static final String NAME = "Maria Silva";
    private static final String PASSWORD = "Password123#";
    private static final String NEW_PASSWORD = "NewPassword123#";
    private static final String INVALID_TOKEN = "x".repeat(43);

    private static final String SIGNUP = "/users/auth/signup";
    private static final String LOGIN = "/users/auth/login";
    private static final String VERIFY = "/users/auth/verify-email";
    private static final String RESEND = "/users/auth/resend-verification";
    private static final String FORGOT = "/users/auth/forgot-password";
    private static final String RESET = "/users/auth/reset-password";
    private static final String CHANGE_PASSWORD = "/users/me/password";
    private static final String DELETE_REQUEST = "/users/me/deletion/request";
    private static final String DELETE_CONFIRM = "/users/me/deletion/confirm";

    private record Account(
            UUID id,
            String email,
            String username,
            String verificationToken
    ) {
    }

    private MvcTestResult post(String path, Map<String, String> payload)
            throws Exception {

        return mockMvc.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(payload))
                .exchange();
    }

    private MvcTestResult authenticatedPost(
            String path,
            String jwt,
            Map<String, String> payload
    ) throws Exception {

        return mockMvc.post()
                .uri(path)
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(payload))
                .exchange();
    }

    private MvcTestResult login(String email, String password)
            throws Exception {

        return post(LOGIN, Map.of(
                "login", email,
                "password", password
        ));
    }

    private String loginAndGetToken(Account account, String password)
            throws Exception {

        MvcTestResult result = login(account.email(), password);

        assertThat(result).hasStatus(HttpStatus.OK);

        String jwt = objectMapper.readTree(
                result.getResponse().getContentAsString()
        ).get("accessToken").asText();

        assertThat(jwt).isNotBlank();

        return jwt;
    }

    private String hashToken(String rawToken) throws Exception {

        byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(rawToken.getBytes(StandardCharsets.UTF_8));

        return HexFormat.of().formatHex(hash);
    }

    private String tokenFromUrl(String actionUrl, String page) {

        String prefix = FRONTEND + page + "?token=";

        assertThat(actionUrl).startsWith(prefix);

        String token = actionUrl.substring(prefix.length());

        assertThat(token).matches("[A-Za-z0-9_-]{43}");

        return token;
    }

    private String captureVerificationToken(String email) {

        ArgumentCaptor<String> url =
                ArgumentCaptor.forClass(String.class);

        verify(emailService).sendVerificationEmail(
                eq(email), eq(NAME), url.capture()
        );

        return tokenFromUrl(url.getValue(), "/verify-email");
    }

    private Account signup() throws Exception {

        String username = "user" + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 16);

        String email = username + "@example.com";

        MvcTestResult result = post(SIGNUP, Map.of(
                "name", NAME,
                "email", email,
                "username", username,
                "password", PASSWORD,
                "privacy", "PUBLIC"
        ));

        assertThat(result).hasStatus(HttpStatus.CREATED);

        User user = userRepository.findByEmailOrUsername(
                email, username
        ).orElseThrow();

        assertThat(user.isEmailVerified()).isFalse();

        String verificationToken = captureVerificationToken(email);

        return new Account(
                user.getUuid(), email, username, verificationToken
        );
    }

    private void verifyAccount(Account account) throws Exception {

        assertThat(post(VERIFY, Map.of(
                "token", account.verificationToken()
        ))).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(userRepository.findById(account.id())
                .orElseThrow().isEmailVerified()).isTrue();
    }

    private Account signupAndVerify() throws Exception {

        Account account = signup();

        verifyAccount(account);

        return account;
    }

    private String requestPasswordReset(Account account) throws Exception {

        assertThat(post(FORGOT, Map.of(
                "email", account.email()
        ))).hasStatus(HttpStatus.NO_CONTENT);

        ArgumentCaptor<String> url =
                ArgumentCaptor.forClass(String.class);

        verify(emailService).sendPasswordResetEmail(
                eq(account.email()), eq(NAME), url.capture()
        );

        return tokenFromUrl(url.getValue(), "/reset-password");
    }

    private String requestAccountDeletion(Account account, String jwt)
            throws Exception {

        assertThat(authenticatedPost(
                DELETE_REQUEST, jwt, Map.of("currentPassword", PASSWORD)
        )).hasStatus(HttpStatus.NO_CONTENT);

        ArgumentCaptor<String> url =
                ArgumentCaptor.forClass(String.class);

        verify(emailService).sendAccountDeletionEmail(
                eq(account.email()), eq(NAME), url.capture()
        );

        return tokenFromUrl(url.getValue(), "/delete-account");
    }

    private MvcTestResult resetPassword(String token, String newPassword)
            throws Exception {

        return post(RESET, Map.of(
                "token", token,
                "newPassword", newPassword
        ));
    }

    private MvcTestResult confirmDeletion(String jwt, String token)
            throws Exception {

        return authenticatedPost(
                DELETE_CONFIRM, jwt, Map.of("token", token)
        );
    }

    private boolean tokenExists(String rawToken) throws Exception {

        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM email_tokens WHERE token_hash = ?",
                Long.class,
                hashToken(rawToken)
        ) == 1L;
    }

    private boolean tokenWasUsed(String rawToken) throws Exception {

        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT used_at IS NOT NULL FROM email_tokens WHERE token_hash = ?",
                Boolean.class,
                hashToken(rawToken)
        ));
    }

    private void assertTokenStored(
            Account account, String rawToken, EmailTokenType type
    ) throws Exception {

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM email_tokens
                WHERE user_id = ? AND token_hash = ? AND type = ?
                AND used_at IS NULL
                """,
                Long.class,
                account.id(), hashToken(rawToken), type.name()
        )).isEqualTo(1L);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM email_tokens WHERE token_hash = ?",
                Long.class,
                rawToken
        )).isZero();
    }

    private void expireToken(String rawToken) throws Exception {

        LocalDateTime now = LocalDateTime.now();

        int updated = jdbc.update("""
                UPDATE email_tokens
                SET created_at = ?, expires_at = ?
                WHERE token_hash = ?
                """,
                Timestamp.valueOf(now.minusHours(2)),
                Timestamp.valueOf(now.minusHours(1)),
                hashToken(rawToken));

        assertThat(updated).isEqualTo(1);
    }

    private long tokenCount(UUID userId) {

        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM email_tokens WHERE user_id = ?",
                Long.class,
                userId
        );
    }

    @Test
    void shouldSignUpSendVerificationAndStoreOnlyHashedToken()
            throws Exception {

        Account account = signup();

        assertTokenStored(
                account,
                account.verificationToken(),
                EmailTokenType.EMAIL_VERIFICATION
        );

        assertThat(login(account.email(), PASSWORD))
                .hasStatus(HttpStatus.FORBIDDEN);

        verifyNoMoreInteractions(emailService);
    }

    @Test
    void shouldVerifyEmailAllowLoginAndRejectTokenReuse()
            throws Exception {

        Account account = signup();

        verifyAccount(account);

        assertThat(tokenWasUsed(account.verificationToken())).isTrue();

        String jwt = loginAndGetToken(account, PASSWORD);

        assertThat(mockMvc.get()
                .uri("/users/me")
                .header("Authorization", "Bearer " + jwt)
                .exchange())
                .hasStatus(HttpStatus.OK);

        assertThat(post(VERIFY, Map.of(
                "token", account.verificationToken()
        ))).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoMoreInteractions(emailService);
    }

    @Test
    void shouldResendVerificationAndInvalidatePreviousToken()
            throws Exception {

        Account account = signup();

        clearInvocations(emailService);

        assertThat(post(RESEND, Map.of(
                "email", account.email()
        ))).hasStatus(HttpStatus.NO_CONTENT);

        String newToken = captureVerificationToken(account.email());

        assertThat(newToken).isNotEqualTo(account.verificationToken());

        assertThat(tokenExists(account.verificationToken())).isFalse();

        assertTokenStored(
                account, newToken, EmailTokenType.EMAIL_VERIFICATION
        );

        assertThat(post(VERIFY, Map.of(
                "token", account.verificationToken()
        ))).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(post(VERIFY, Map.of(
                "token", newToken
        ))).hasStatus(HttpStatus.NO_CONTENT);

        loginAndGetToken(account, PASSWORD);
    }

    @Test
    void shouldReturnSameResendStatusForUnknownAndVerifiedEmail()
            throws Exception {

        Account account = signupAndVerify();

        clearInvocations(emailService);

        long before = tokenCount(account.id());

        assertThat(post(RESEND, Map.of(
                "email", account.email()
        ))).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(post(RESEND, Map.of(
                "email", "unknown" + UUID.randomUUID() + "@example.com"
        ))).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(tokenCount(account.id())).isEqualTo(before);

        verifyNoInteractions(emailService);
    }

    @Test
    void shouldRejectVerificationTokenOnPasswordResetEndpoint()
            throws Exception {

        Account account = signup();

        assertThat(resetPassword(
                account.verificationToken(), NEW_PASSWORD
        )).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(tokenWasUsed(account.verificationToken())).isFalse();

        verifyAccount(account);

        loginAndGetToken(account, PASSWORD);

        assertThat(login(account.email(), NEW_PASSWORD))
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verify(emailService, never())
                .sendPasswordChangedEmail(anyString(), anyString());
    }

    @Test
    void shouldRejectUnknownToken()
            throws Exception {

        assertThat(post(VERIFY, Map.of(
                "token", INVALID_TOKEN
        ))).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(resetPassword(INVALID_TOKEN, NEW_PASSWORD))
                .hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(emailService);
    }

    @Test
    void shouldRejectExpiredVerificationToken()
            throws Exception {

        Account account = signup();

        expireToken(account.verificationToken());

        assertThat(post(VERIFY, Map.of(
                "token", account.verificationToken()
        ))).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(tokenWasUsed(account.verificationToken())).isFalse();

        assertThat(userRepository.findById(account.id())
                .orElseThrow().isEmailVerified()).isFalse();

        assertThat(login(account.email(), PASSWORD))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldResetPasswordSendNotificationAndInvalidateSensitiveTokens()
            throws Exception {

        Account account = signupAndVerify();

        String oldJwt = loginAndGetToken(account, PASSWORD);

        String deletionToken = requestAccountDeletion(account, oldJwt);

        String resetToken = requestPasswordReset(account);

        assertTokenStored(
                account, resetToken, EmailTokenType.PASSWORD_RESET
        );

        assertThat(resetPassword(resetToken, NEW_PASSWORD))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(tokenWasUsed(resetToken)).isTrue();

        assertThat(tokenExists(deletionToken)).isFalse();

        verify(emailService).sendPasswordChangedEmail(
                account.email(), NAME
        );

        assertThat(login(account.email(), PASSWORD))
                .hasStatus(HttpStatus.UNAUTHORIZED);

        String newJwt = loginAndGetToken(account, NEW_PASSWORD);

        assertThat(resetPassword(resetToken, PASSWORD))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(confirmDeletion(newJwt, deletionToken))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(userRepository.existsById(account.id())).isTrue();

        loginAndGetToken(account, NEW_PASSWORD);

        verify(emailService, times(1)).sendPasswordChangedEmail(
                account.email(), NAME
        );
    }

    @Test
    void shouldReturnSameForgotPasswordStatusForUnknownAndUnverifiedEmail()
            throws Exception {

        Account account = signup();

        clearInvocations(emailService);

        long before = tokenCount(account.id());

        assertThat(post(FORGOT, Map.of(
                "email", account.email()
        ))).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(post(FORGOT, Map.of(
                "email", "unknown" + UUID.randomUUID() + "@example.com"
        ))).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(tokenCount(account.id())).isEqualTo(before);

        verifyNoInteractions(emailService);
    }

    @Test
    void shouldRejectExpiredResetTokenWithoutChangingPassword()
            throws Exception {

        Account account = signupAndVerify();

        String token = requestPasswordReset(account);

        expireToken(token);

        assertThat(resetPassword(token, NEW_PASSWORD))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(tokenWasUsed(token)).isFalse();

        loginAndGetToken(account, PASSWORD);

        assertThat(login(account.email(), NEW_PASSWORD))
                .hasStatus(HttpStatus.UNAUTHORIZED);

        verify(emailService, never())
                .sendPasswordChangedEmail(anyString(), anyString());
    }

    @Test
    void shouldRejectInvalidNewPasswordWithoutConsumingResetToken()
            throws Exception {

        Account account = signupAndVerify();

        String token = requestPasswordReset(account);

        assertThat(resetPassword(token, "weak"))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(tokenWasUsed(token)).isFalse();

        loginAndGetToken(account, PASSWORD);

        verify(emailService, never())
                .sendPasswordChangedEmail(anyString(), anyString());

        assertThat(resetPassword(token, NEW_PASSWORD))
                .hasStatus(HttpStatus.NO_CONTENT);

        loginAndGetToken(account, NEW_PASSWORD);

        verify(emailService).sendPasswordChangedEmail(
                account.email(), NAME
        );
    }

    @Test
    void shouldInvalidatePreviousResetTokenWhenRequestingAnother()
            throws Exception {

        Account account = signupAndVerify();

        String oldToken = requestPasswordReset(account);

        clearInvocations(emailService);

        String newToken = requestPasswordReset(account);

        assertThat(newToken).isNotEqualTo(oldToken);
        assertThat(tokenExists(oldToken)).isFalse();

        assertThat(resetPassword(oldToken, NEW_PASSWORD))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(resetPassword(newToken, NEW_PASSWORD))
                .hasStatus(HttpStatus.NO_CONTENT);

        loginAndGetToken(account, NEW_PASSWORD);

        verify(emailService).sendPasswordChangedEmail(
                account.email(), NAME
        );
    }

    @Test
    void shouldSendPasswordChangedNotificationAndInvalidatePendingTokens()
            throws Exception {

        Account account = signupAndVerify();

        String jwt = loginAndGetToken(account, PASSWORD);

        String resetToken = requestPasswordReset(account);

        String deletionToken = requestAccountDeletion(account, jwt);

        assertThat(mockMvc.put()
                .uri(CHANGE_PASSWORD)
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "currentPassword", PASSWORD,
                        "newPassword", NEW_PASSWORD
                )))
                .exchange())
                .hasStatus(HttpStatus.NO_CONTENT);

        verify(emailService).sendPasswordChangedEmail(
                account.email(), NAME
        );

        assertThat(tokenExists(resetToken)).isFalse();
        assertThat(tokenExists(deletionToken)).isFalse();

        assertThat(login(account.email(), PASSWORD))
                .hasStatus(HttpStatus.UNAUTHORIZED);

        String newJwt = loginAndGetToken(account, NEW_PASSWORD);

        assertThat(resetPassword(resetToken, PASSWORD))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(confirmDeletion(newJwt, deletionToken))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(userRepository.existsById(account.id())).isTrue();

        verify(emailService, times(1)).sendPasswordChangedEmail(
                account.email(), NAME
        );
    }

    @Test
    void shouldRejectDeletionRequestWhenCurrentPasswordIsIncorrect()
            throws Exception {

        Account account = signupAndVerify();

        String jwt = loginAndGetToken(account, PASSWORD);

        long before = tokenCount(account.id());

        clearInvocations(emailService);

        assertThat(authenticatedPost(
                DELETE_REQUEST, jwt, Map.of(
                        "currentPassword", "WrongPassword123#"
                )
        )).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(tokenCount(account.id())).isEqualTo(before);

        assertThat(userRepository.existsById(account.id())).isTrue();

        verifyNoInteractions(emailService);
    }

    @Test
    void shouldRequireAuthenticationForBothDeletionEndpoints()
            throws Exception {

        assertThat(post(DELETE_REQUEST, Map.of(
                "currentPassword", PASSWORD
        ))).hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(post(DELETE_CONFIRM, Map.of(
                "token", INVALID_TOKEN
        ))).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(emailService);
    }

    @Test
    void shouldRejectDeletionTokenFromAnotherUserWithoutConsumingIt()
            throws Exception {

        Account owner = signupAndVerify();
        Account other = signupAndVerify();

        String ownerJwt = loginAndGetToken(owner, PASSWORD);
        String otherJwt = loginAndGetToken(other, PASSWORD);

        String token = requestAccountDeletion(owner, ownerJwt);

        assertTokenStored(owner, token, EmailTokenType.ACCOUNT_DELETION);

        assertThat(confirmDeletion(otherJwt, token))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(tokenWasUsed(token)).isFalse();

        assertThat(userRepository.existsById(owner.id())).isTrue();
        assertThat(userRepository.existsById(other.id())).isTrue();

        verify(emailService, never()).sendAccountDeletedEmail(
                anyString(), anyString()
        );

        assertThat(confirmDeletion(ownerJwt, token))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(userRepository.existsById(owner.id())).isFalse();
        assertThat(userRepository.existsById(other.id())).isTrue();

        verify(emailService).sendAccountDeletedEmail(owner.email(), NAME);
    }

    @Test
    void shouldRejectExpiredAccountDeletionToken()
            throws Exception {

        Account account = signupAndVerify();

        String jwt = loginAndGetToken(account, PASSWORD);

        String token = requestAccountDeletion(account, jwt);

        expireToken(token);

        assertThat(confirmDeletion(jwt, token))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(tokenWasUsed(token)).isFalse();
        assertThat(userRepository.existsById(account.id())).isTrue();

        verify(emailService, never()).sendAccountDeletedEmail(
                anyString(), anyString()
        );

        loginAndGetToken(account, PASSWORD);
    }

    private UUID publishMemory(String jwt, String photoKey)
            throws Exception {

        when(s3Service.uploadMemoryPicture(any(MultipartFile.class)))
                .thenReturn(photoKey);

        when(s3Service.generatePresignedUrl(photoKey))
                .thenReturn("https://example.com/photo.jpg");

        MockMultipartFile photo = new MockMultipartFile(
                "photo",
                "memory.jpg",
                MediaType.IMAGE_JPEG_VALUE,
                new byte[]{1, 2, 3}
        );

        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", "Uma memória de outono")
                .param("description", "Um dia especial.")
                .param("visibility", "PUBLIC")
                .header("Authorization", "Bearer " + jwt)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        return UUID.fromString(objectMapper.readTree(
                result.getResponse().getContentAsString()
        ).get("uuid").asText());
    }

    @Test
    void shouldDeleteAccountRelatedDataAndPicturesWithoutAffectingOtherUser()
            throws Exception {

        Account owner = signupAndVerify();
        Account other = signupAndVerify();

        String ownerJwt = loginAndGetToken(owner, PASSWORD);
        String otherJwt = loginAndGetToken(other, PASSWORD);

        String ownerPhoto = "memories/" + UUID.randomUUID() + ".jpg";
        String otherPhoto = "memories/" + UUID.randomUUID() + ".jpg";
        String profilePhoto = "profiles/" + UUID.randomUUID() + ".jpg";

        UUID ownerMemory = publishMemory(ownerJwt, ownerPhoto);
        UUID otherMemory = publishMemory(otherJwt, otherPhoto);

        assertThat(jdbc.update(
                "UPDATE users SET profile_picture = ? WHERE uuid = ?",
                profilePhoto, owner.id()
        )).isEqualTo(1);

        assertThat(mockMvc.post()
                .uri("/users/{id}/follow", other.id())
                .header("Authorization", "Bearer " + ownerJwt)
                .exchange())
                .hasStatus(HttpStatus.NO_CONTENT);

        UUID commentId = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO comments
                    (uuid, user_id, memory_id, text, created_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                commentId, owner.id(), otherMemory,
                "Uma lembrança bonita.",
                Timestamp.valueOf(LocalDateTime.now()));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_followers WHERE follower_id = ? AND following_id = ?",
                Long.class, owner.id(), other.id()
        )).isEqualTo(1L);

        // Requesting deletion must not delete anything yet.
        String token = requestAccountDeletion(owner, ownerJwt);

        assertThat(userRepository.existsById(owner.id())).isTrue();

        assertTokenStored(owner, token, EmailTokenType.ACCOUNT_DELETION);

        assertThat(confirmDeletion(ownerJwt, token))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(userRepository.existsById(owner.id())).isFalse();
        assertThat(userRepository.existsById(other.id())).isTrue();

        assertThat(tokenCount(owner.id())).isZero();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM memories WHERE uuid = ?",
                Long.class, ownerMemory
        )).isZero();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM memories WHERE uuid = ?",
                Long.class, otherMemory
        )).isEqualTo(1L);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM comments WHERE uuid = ?",
                Long.class, commentId
        )).isZero();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM user_followers
                WHERE follower_id = ? OR following_id = ?
                """,
                Long.class, owner.id(), owner.id()
        )).isZero();

        verify(s3Service).deletePicture(ownerPhoto);
        verify(s3Service).deletePicture(profilePhoto);
        verify(s3Service, never()).deletePicture(otherPhoto);

        verify(emailService).sendAccountDeletedEmail(owner.email(), NAME);

        assertThat(login(owner.email(), PASSWORD))
                .hasStatus(HttpStatus.UNAUTHORIZED);

        loginAndGetToken(other, PASSWORD);
    }
}

