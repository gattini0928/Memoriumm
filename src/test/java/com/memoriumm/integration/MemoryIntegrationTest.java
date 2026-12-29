package com.memoriumm.integration;

import com.memoriumm.dtos.CreateUserDTO;
import com.memoriumm.dtos.LoginRequestDTO;
import com.memoriumm.entities.Memory;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.repositories.MemoryRepository;
import com.memoriumm.repositories.UserRepository;
import com.memoriumm.repositories.FollowRequestRepository;
import com.memoriumm.services.EmailService;
import com.memoriumm.services.S3Service;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "app.frontend-url=http://localhost:5173")
@AutoConfigureMockMvc
@Testcontainers
@Transactional
class MemoryIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16");

    @Autowired
    private MockMvcTester mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MemoryRepository repository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private FollowRequestRepository followRequestRepository;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private S3Service s3Service;

    @MockitoBean
    private EmailService emailService;

    private static final String TITLE = "Uma memória de outono";
    private static final String DESCRIPTION = "Um dia especial.";
    private static final String PHOTO_KEY = "memories/test-photo.jpg";
    private static final String PHOTO_URL = "https://example.com/photo.jpg";
    private static final String PASSWORD = "Password123#";
    private static final int MEMORY_PAGE_SIZE = 10;

    private record AuthenticatedUser(
            UUID uuid,
            String username,
            String token
    ) {
    }

    @BeforeEach
    void setUp() {
        when(s3Service.uploadMemoryPicture(any(MultipartFile.class)))
                .thenReturn(PHOTO_KEY);

        when(s3Service.generatePresignedUrl(PHOTO_KEY))
                .thenReturn(PHOTO_URL);
    }

    private String createUserAndGetToken(CreateUserDTO userDTO)
            throws Exception {

        MvcTestResult signupResult = mockMvc.post()
                .uri("/users/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(userDTO))
                .exchange();

        assertThat(signupResult).hasStatus(HttpStatus.CREATED);

        // Fixture de conta verificada: estes testes são de memórias,
        // não do fluxo de confirmação de e-mail.
        User registeredUser = userRepository.findByEmailOrUsername(
                userDTO.email(),
                userDTO.username()
        ).orElseThrow();

        registeredUser.setEmailVerified(true);
        userRepository.saveAndFlush(registeredUser);
        entityManager.clear();

        LoginRequestDTO loginDTO = new LoginRequestDTO(
                userDTO.email(),
                userDTO.password()
        );

        MvcTestResult loginResult = mockMvc.post()
                .uri("/users/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginDTO))
                .exchange();

        assertThat(loginResult).hasStatus(HttpStatus.OK);

        return objectMapper.readTree(
                loginResult.getResponse().getContentAsString()
        ).get("accessToken").asText();
    }

    private AuthenticatedUser createUser(PrivacyTypes privacy)
            throws Exception {

        String username = "user" + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 16);

        CreateUserDTO dto = new CreateUserDTO(
                "Maria Silva",
                username + "@example.com",
                username,
                PASSWORD,
                privacy
        );

        String token = createUserAndGetToken(dto);

        User user = userRepository.findByEmailOrUsername(
                dto.email(),
                dto.username()
        ).orElseThrow();

        return new AuthenticatedUser(
                user.getUuid(),
                user.getUsername(),
                token
        );
    }

    private MockMultipartFile createPhoto() {
        return new MockMultipartFile(
                "photo",
                "memory.jpg",
                MediaType.IMAGE_JPEG_VALUE,
                new byte[]{1, 2, 3}
        );
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private UUID publishMemory(
            AuthenticatedUser author,
            String title,
            PrivacyTypes visibility
    ) throws Exception {

        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(createPhoto())
                .param("title", title)
                .param("description", DESCRIPTION)
                .param("visibility", visibility.name())
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        UUID memoryID = UUID.fromString(
                objectMapper.readTree(
                        result.getResponse().getContentAsString()
                ).get("uuid").asText()
        );

        flushAndClear();

        return memoryID;
    }

    @Test
    void contextLoads() {
    }

    @Test
    void shouldPublishAndPersistPublicMemory() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(createPhoto())
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        assertThat(result).bodyJson()
                .extractingPath("$.createdAt")
                .isNotNull();

        assertThat(result).bodyJson()
                .extractingPath("$.title")
                .isEqualTo(TITLE);

        assertThat(result).bodyJson()
                .extractingPath("$.description")
                .isEqualTo(DESCRIPTION);

        assertThat(result).bodyJson()
                .extractingPath("$.photo")
                .isEqualTo(PHOTO_URL);

        assertThat(result).bodyJson()
                .extractingPath("$.visibility")
                .isEqualTo("PUBLIC");

        assertThat(result).bodyJson()
                .extractingPath("$.author.uuid")
                .isEqualTo(author.uuid().toString());

        UUID memoryID = UUID.fromString(
                objectMapper.readTree(
                        result.getResponse().getContentAsString()
                ).get("uuid").asText()
        );

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getTitle()).isEqualTo(TITLE);
        assertThat(memory.getDescription()).isEqualTo(DESCRIPTION);
        assertThat(memory.getPhoto()).isEqualTo(PHOTO_KEY);
        assertThat(memory.getVisibility()).isEqualTo(PrivacyTypes.PUBLIC);
        assertThat(memory.getUser().getUuid()).isEqualTo(author.uuid());
        assertThat(memory.isPinned()).isFalse();
        assertThat(memory.getCreatedAt()).isNotNull();
        assertThat(memory.getLikes()).isEmpty();
        assertThat(memory.getAutumnHypes()).isEmpty();
        assertThat(memory.getComments()).isEmpty();
        assertThat(memory.getTags()).isEmpty();

        verify(s3Service).uploadMemoryPicture(any(MultipartFile.class));
    }

    @Test
    void shouldPublishAndPersistPrivateMemory() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author,
                TITLE,
                PrivacyTypes.PRIVATE
        );

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getVisibility())
                .isEqualTo(PrivacyTypes.PRIVATE);

        assertThat(memory.getUser().getUuid())
                .isEqualTo(author.uuid());

        assertThat(memory.getPhoto())
                .isEqualTo(PHOTO_KEY);
    }

    @Test
    void shouldRejectInvalidMemoryWithoutPersistingIt() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(createPhoto())
                .param("title", "")
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        flushAndClear();

        assertThat(
                repository.findAllByUser_UuidOrderByCreatedAtDesc(
                        author.uuid()
                )
        ).isEmpty();

        verify(s3Service, never())
                .uploadMemoryPicture(any(MultipartFile.class));
    }

    @Test
    void shouldRejectUnauthenticatedMemoryPublication() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(createPhoto())
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(repository.count()).isZero();

        verify(s3Service, never())
                .uploadMemoryPicture(any(MultipartFile.class));
    }

    private void followUser(
            AuthenticatedUser follower,
            AuthenticatedUser followed
    ) {
        MvcTestResult result = mockMvc.post()
                .uri("/users/{id}/follow", followed.uuid())
                .header("Authorization", "Bearer " + follower.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();
    }

    private void acceptFollowRequest(
            AuthenticatedUser requester,
            AuthenticatedUser recipient
    ) {
        UUID requestID = followRequestRepository
                .findAllByRecipient_UuidOrderByCreatedAtDescUuidDesc(
                        recipient.uuid(), Pageable.unpaged()
                )
                .stream()
                .filter(request -> request.getRequester()
                        .getUuid().equals(requester.uuid()))
                .findFirst()
                .orElseThrow()
                .getUuid();

        MvcTestResult result = mockMvc.post()
                .uri("/users/me/follow-requests/{id}/accept", requestID)
                .header("Authorization", "Bearer " + recipient.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();
    }

    @Test
    void shouldFindPublicMemoryFromPublicUser() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.author.uuid")
                .isEqualTo(author.uuid().toString());

        assertThat(result).bodyJson()
                .extractingPath("$.title")
                .isEqualTo(TITLE);

        assertThat(result).bodyJson()
                .extractingPath("$.photo")
                .isEqualTo(PHOTO_URL);

        assertThat(result).bodyJson()
                .extractingPath("$.liked")
                .isEqualTo(false);

        assertThat(result).bodyJson()
                .extractingPath("$.autumnHyped")
                .isEqualTo(false);
    }

    @Test
    void shouldAllowAuthorToFindOwnPrivateMemory() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PRIVATE
        );

        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.visibility")
                .isEqualTo("PRIVATE");
    }

    @Test
    void shouldHidePrivateMemoryFromAnotherUser() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PRIVATE
        );

        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(repository.existsById(memoryID)).isTrue();
    }

    @Test
    void shouldHidePublicMemoryFromUnfollowedPrivateProfile()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldHideMemoryWhileFollowRequestIsPending()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        followUser(viewer, author);

        assertThat(
                followRequestRepository.findAllByRecipient_UuidOrderByCreatedAtDescUuidDesc(
                        author.uuid(), Pageable.unpaged()
                ).getContent()
        ).hasSize(1);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldAllowMemoryAccessAfterFollowRequestIsAccepted()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        followUser(viewer, author);
        acceptFollowRequest(viewer, author);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.author.uuid")
                .isEqualTo(author.uuid().toString());
    }

    @Test
    void shouldHidePrivateMemoryEvenFromAcceptedFollower()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PRIVATE
        );

        followUser(viewer, author);
        acceptFollowRequest(viewer, author);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldReturnNotFoundForNonexistentMemory() throws Exception {
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", UUID.randomUUID())
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRejectUnauthenticatedMemoryAccess() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturnAllOwnMemories() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser anotherUser = createUser(PrivacyTypes.PUBLIC);

        UUID publicMemoryID = publishMemory(
                author, "Memória pública", PrivacyTypes.PUBLIC
        );

        UUID privateMemoryID = publishMemory(
                author, "Memória privada", PrivacyTypes.PRIVATE
        );

        publishMemory(
                anotherUser, "Outra memória", PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactlyInAnyOrder(
                        publicMemoryID.toString(),
                        privateMemoryID.toString()
                );

        assertMemoryPageMetadata(result, 0, 2);
    }

    @Test
    void shouldReturnEmptyOwnMemoriesWhenUserHasNone()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser anotherUser = createUser(PrivacyTypes.PUBLIC);

        publishMemory(anotherUser, TITLE, PrivacyTypes.PUBLIC);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertEmptyMemoryPage(result);
    }

    @Test
    void shouldRejectUnauthenticatedOwnMemoriesAccess() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/me")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturnOnlyPublicMemoriesFromPublicProfile()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID publicMemoryID = publishMemory(
                author, "Memória pública", PrivacyTypes.PUBLIC
        );

        publishMemory(
                author, "Memória privada", PrivacyTypes.PRIVATE
        );

        publishMemory(
                viewer, "Outra memória", PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}", author.uuid())
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(publicMemoryID.toString());

        assertMemoryPageMetadata(result, 0, 1);
    }

    @Test
    void shouldHideMemoriesFromUnfollowedPrivateProfile()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        publishMemory(
                author, "Memória pública", PrivacyTypes.PUBLIC
        );

        publishMemory(
                author, "Memória privada", PrivacyTypes.PRIVATE
        );

        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}", author.uuid())
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertEmptyMemoryPage(result);
    }

    @Test
    void shouldReturnPublicProfileMemoriesToAcceptedFollower()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID publicMemoryID = publishMemory(
                author, "Memória pública", PrivacyTypes.PUBLIC
        );

        publishMemory(
                author, "Memória privada", PrivacyTypes.PRIVATE
        );

        followUser(viewer, author);
        acceptFollowRequest(viewer, author);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}", author.uuid())
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(publicMemoryID.toString());

        assertMemoryPageMetadata(result, 0, 1);
    }

    @Test
    void shouldReturnAllProfileMemoriesWhenViewerIsOwner()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);

        UUID publicMemoryID = publishMemory(
                author, "Memória pública", PrivacyTypes.PUBLIC
        );

        UUID privateMemoryID = publishMemory(
                author, "Memória privada", PrivacyTypes.PRIVATE
        );

        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}", author.uuid())
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactlyInAnyOrder(
                        publicMemoryID.toString(),
                        privateMemoryID.toString()
                );

        assertMemoryPageMetadata(result, 0, 2);
    }

    @Test
    void shouldReturnNotFoundForNonexistentMemoryProfile()
            throws Exception {

        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}", UUID.randomUUID())
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRejectUnauthenticatedProfileMemoriesAccess() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}", UUID.randomUUID())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturnOnlyEligibleMemoriesInForYouFeed()
            throws Exception {

        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser publicAuthor = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser privateAuthor = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser followedAuthor = createUser(PrivacyTypes.PRIVATE);

        UUID publicMemoryID = publishMemory(
                publicAuthor, "Memória pública", PrivacyTypes.PUBLIC
        );

        publishMemory(
                publicAuthor, "Memória privada", PrivacyTypes.PRIVATE
        );

        publishMemory(
                privateAuthor, "Perfil privado", PrivacyTypes.PUBLIC
        );

        UUID followedMemoryID = publishMemory(
                followedAuthor, "Seguidor aprovado", PrivacyTypes.PUBLIC
        );

        publishMemory(
                followedAuthor, "Memória restrita", PrivacyTypes.PRIVATE
        );

        UUID ownMemoryID = publishMemory(
                viewer, "Minha memória", PrivacyTypes.PUBLIC
        );

        publishMemory(
                viewer, "Minha memória privada", PrivacyTypes.PRIVATE
        );

        followUser(viewer, followedAuthor);
        acceptFollowRequest(viewer, followedAuthor);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/for-you")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactlyInAnyOrder(
                        publicMemoryID.toString(),
                        followedMemoryID.toString(),
                        ownMemoryID.toString()
                );

        assertMemoryPageMetadata(result, 0, 3);
    }

    @Test
    void shouldExcludeMemoriesFromPendingFollowRequestsInForYou()
            throws Exception {

        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);

        publishMemory(author, TITLE, PrivacyTypes.PUBLIC);

        followUser(viewer, author);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/for-you")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertEmptyMemoryPage(result);
    }

    @Test
    void shouldReturnEmptyForYouFeedWhenNoMemoriesExist()
            throws Exception {

        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/for-you")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertEmptyMemoryPage(result);
    }

    @Test
    void shouldRejectUnauthenticatedForYouAccess() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/for-you")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturnOnlyPublicMemoriesFromFollowedUsers()
            throws Exception {

        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser publicAuthor = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser privateAuthor = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser unfollowedAuthor = createUser(PrivacyTypes.PUBLIC);

        UUID publicMemoryID = publishMemory(
                publicAuthor, "Perfil público", PrivacyTypes.PUBLIC
        );

        UUID privateProfileMemoryID = publishMemory(
                privateAuthor, "Perfil privado", PrivacyTypes.PUBLIC
        );

        publishMemory(
                publicAuthor, "Memória privada", PrivacyTypes.PRIVATE
        );

        publishMemory(
                privateAuthor, "Memória restrita", PrivacyTypes.PRIVATE
        );

        publishMemory(
                unfollowedAuthor, "Perfil não seguido", PrivacyTypes.PUBLIC
        );

        publishMemory(
                viewer, "Minha memória", PrivacyTypes.PUBLIC
        );

        followUser(viewer, publicAuthor);
        followUser(viewer, privateAuthor);
        acceptFollowRequest(viewer, privateAuthor);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/following")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactlyInAnyOrder(
                        publicMemoryID.toString(),
                        privateProfileMemoryID.toString()
                );

        assertMemoryPageMetadata(result, 0, 2);
    }

    @Test
    void shouldExcludePendingFollowRequestsFromFollowingFeed()
            throws Exception {

        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);

        publishMemory(author, TITLE, PrivacyTypes.PUBLIC);

        followUser(viewer, author);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/following")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertEmptyMemoryPage(result);
    }

    @Test
    void shouldRemoveMemoriesFromFollowingFeedAfterUnfollow()
            throws Exception {

        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        followUser(viewer, author);

        MvcTestResult beforeUnfollow = mockMvc.get()
                .uri("/memories/following")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(beforeUnfollow).hasStatus(HttpStatus.OK);

        assertThat(beforeUnfollow).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(memoryID.toString());

        MvcTestResult unfollowResult = mockMvc.post()
                .uri("/users/{id}/unfollow", author.uuid())
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(unfollowResult).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();

        MvcTestResult result = mockMvc.get()
                .uri("/memories/following")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertEmptyMemoryPage(result);

        assertMemoryPageMetadata(beforeUnfollow, 0, 1);
    }

    @Test
    void shouldReturnEmptyFollowingFeedWhenUserFollowsNobody()
            throws Exception {

        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        publishMemory(author, TITLE, PrivacyTypes.PUBLIC);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/following")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertEmptyMemoryPage(result);
    }

    @Test
    void shouldRejectUnauthenticatedFollowingFeedAccess() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/following")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private void assertMemoryPageMetadata(
            MvcTestResult result,
            int pageNumber,
            int totalElements
    ) {
        assertThat(result).bodyJson()
                .extractingPath("$.page.number")
                .isEqualTo(pageNumber);

        assertThat(result).bodyJson()
                .extractingPath("$.page.size")
                .isEqualTo(MEMORY_PAGE_SIZE);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalElements")
                .isEqualTo(totalElements);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalPages")
                .isEqualTo((totalElements + MEMORY_PAGE_SIZE - 1) / MEMORY_PAGE_SIZE);
    }

    private void assertEmptyMemoryPage(MvcTestResult result) {
        assertThat(result).bodyJson()
                .extractingPath("$.content")
                .asArray()
                .isEmpty();

        assertMemoryPageMetadata(result, 0, 0);
    }

    private MvcTestResult assertMemoryPage(
            AuthenticatedUser viewer,
            String endpoint,
            int pageNumber,
            int totalElements,
            List<UUID> expectedIds
    ) {
        MvcTestResult result = mockMvc.get()
                .uri(endpoint + "?page=" + pageNumber)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        if (expectedIds.isEmpty()) {
            assertThat(result).bodyJson()
                    .extractingPath("$.content")
                    .asArray()
                    .isEmpty();
        } else {
            assertThat(result).bodyJson()
                    .extractingPath("$.content[*].uuid")
                    .asArray()
                    .containsExactlyElementsOf(
                            expectedIds.stream().map(UUID::toString).toList()
                    );
        }

        assertMemoryPageMetadata(result, pageNumber, totalElements);
        return result;
    }

    private void assertTwoMemoryPages(
            AuthenticatedUser viewer,
            String endpoint,
            List<UUID> expectedIds
    ) {
        assertThat(expectedIds).hasSize(MEMORY_PAGE_SIZE + 1);

        assertMemoryPage(viewer, endpoint, 0, expectedIds.size(),
                expectedIds.subList(0, MEMORY_PAGE_SIZE));

        assertMemoryPage(viewer, endpoint, 1, expectedIds.size(),
                expectedIds.subList(MEMORY_PAGE_SIZE, expectedIds.size()));

        assertMemoryPage(viewer, endpoint, 2, expectedIds.size(),
                List.of());
    }

    private Memory persistMemoryForPagination(
            User author,
            String title,
            PrivacyTypes visibility,
            boolean pinned,
            LocalDateTime createdAt
    ) {
        Memory memory = Memory.builder()
                .user(author)
                .title(title)
                .description(DESCRIPTION)
                .photo(PHOTO_KEY)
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

    private List<UUID> persistOrderedMemories(
            User author,
            int quantity,
            PrivacyTypes visibility,
            boolean pinned,
            LocalDateTime start
    ) {
        List<UUID> ids = new ArrayList<>();

        for (int i = 0; i < quantity; i++) {
            Memory memory = persistMemoryForPagination(
                    author,
                    "Memória paginada " + i,
                    visibility,
                    pinned,
                    start.plusMinutes(i)
            );

            ids.add(memory.getUuid());
        }

        return new ArrayList<>(ids.reversed());
    }

    @Test
    void shouldPaginateOwnMemoriesInDescendingCreationOrder()
            throws Exception {
        AuthenticatedUser owner = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser anotherUser = createUser(PrivacyTypes.PUBLIC);

        User author = userRepository.findById(owner.uuid()).orElseThrow();
        User other = userRepository.findById(anotherUser.uuid()).orElseThrow();

        LocalDateTime start = LocalDateTime.now().minusDays(2);

        List<UUID> expectedIds = new ArrayList<>();

        for (int i = 0; i <= MEMORY_PAGE_SIZE; i++) {
            PrivacyTypes visibility = i % 2 == 0
                    ? PrivacyTypes.PUBLIC
                    : PrivacyTypes.PRIVATE;

            expectedIds.add(persistMemoryForPagination(
                    author, "Minha memória " + i, visibility,
                    false, start.plusMinutes(i)
            ).getUuid());
        }

        persistMemoryForPagination(other, "Outra memória",
                PrivacyTypes.PUBLIC, false, start.plusDays(1));

        flushAndClear();

        assertTwoMemoryPages(owner, "/memories/me", expectedIds.reversed());
    }

    @Test
    void shouldPaginateVisibleProfileMemoriesBeforeApplyingPageLimits()
            throws Exception {
        AuthenticatedUser owner = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        followUser(viewer, owner);
        acceptFollowRequest(viewer, owner);

        User author = userRepository.findById(owner.uuid()).orElseThrow();
        User other = userRepository.findById(viewer.uuid()).orElseThrow();

        LocalDateTime start = LocalDateTime.now().minusDays(2);

        List<UUID> expectedIds = persistOrderedMemories(
                author, MEMORY_PAGE_SIZE + 1, PrivacyTypes.PUBLIC,
                false, start
        );

        persistMemoryForPagination(author, "Memória escondida",
                PrivacyTypes.PRIVATE, false, start.plusDays(1));

        persistMemoryForPagination(other, "Memória de outro perfil",
                PrivacyTypes.PUBLIC, false, start.plusDays(1));

        flushAndClear();

        assertTwoMemoryPages(viewer, "/memories/user/" + owner.uuid(),
                expectedIds);
    }

    @Test
    void shouldPaginateForYouMemoriesByScoreAndCreationOrder()
            throws Exception {
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser publicOwner = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser followedOwner = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser privateOwner = createUser(PrivacyTypes.PRIVATE);

        followUser(viewer, followedOwner);
        acceptFollowRequest(viewer, followedOwner);

        User publicAuthor = userRepository.findById(publicOwner.uuid()).orElseThrow();
        User followedAuthor = userRepository.findById(followedOwner.uuid()).orElseThrow();
        User privateAuthor = userRepository.findById(privateOwner.uuid()).orElseThrow();

        LocalDateTime start = LocalDateTime.now().minusDays(2);

        List<UUID> publicIds = persistOrderedMemories(
                publicAuthor, MEMORY_PAGE_SIZE, PrivacyTypes.PUBLIC,
                false, start
        );

        UUID boostedByFollow = persistMemoryForPagination(
                followedAuthor, "Memória de perfil seguido",
                PrivacyTypes.PUBLIC, false, start.minusDays(1)
        ).getUuid();

        persistMemoryForPagination(followedAuthor, "Memória privada seguida",
                PrivacyTypes.PRIVATE, false, start.plusDays(1));

        persistMemoryForPagination(privateAuthor, "Memória de perfil não seguido",
                PrivacyTypes.PUBLIC, false, start.plusDays(1));

        UUID boostedByHype = publicIds.removeLast();

        flushAndClear();

        MvcTestResult hypeResult = mockMvc.post()
                .uri("/memories/autumn-hype/{memoryID}", boostedByHype)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(hypeResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        List<UUID> expectedIds = new ArrayList<>();
        expectedIds.add(boostedByFollow);
        expectedIds.add(boostedByHype);
        expectedIds.addAll(publicIds);

        assertTwoMemoryPages(viewer, "/memories/for-you", expectedIds);
    }

    @Test
    void shouldPaginateOnlyPublicMemoriesFromFollowedUsers()
            throws Exception {
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser followedOwner = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser unfollowedOwner = createUser(PrivacyTypes.PUBLIC);

        followUser(viewer, followedOwner);
        acceptFollowRequest(viewer, followedOwner);

        User followed = userRepository.findById(followedOwner.uuid()).orElseThrow();
        User unfollowed = userRepository.findById(unfollowedOwner.uuid()).orElseThrow();
        User own = userRepository.findById(viewer.uuid()).orElseThrow();

        LocalDateTime start = LocalDateTime.now().minusDays(2);

        List<UUID> expectedIds = persistOrderedMemories(
                followed, MEMORY_PAGE_SIZE + 1, PrivacyTypes.PUBLIC,
                false, start
        );

        persistMemoryForPagination(followed, "Memória privada",
                PrivacyTypes.PRIVATE, false, start.plusDays(1));

        persistMemoryForPagination(unfollowed, "Memória não seguida",
                PrivacyTypes.PUBLIC, false, start.plusDays(1));

        persistMemoryForPagination(own, "Minha própria memória",
                PrivacyTypes.PUBLIC, false, start.plusDays(1));

        flushAndClear();

        assertTwoMemoryPages(viewer, "/memories/following", expectedIds);
    }

    @Test
    void shouldPaginateOnlyVisibleFavoriteMemories()
            throws Exception {
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser owner = createUser(PrivacyTypes.PUBLIC);

        User favoriteOwner = userRepository.findById(viewer.uuid()).orElseThrow();
        User author = userRepository.findById(owner.uuid()).orElseThrow();

        LocalDateTime start = LocalDateTime.now().minusDays(2);

        List<UUID> expectedIds = persistOrderedMemories(
                author, MEMORY_PAGE_SIZE + 1, PrivacyTypes.PUBLIC,
                false, start
        );

        favoriteOwner.getFavorites().addAll(repository.findAllById(expectedIds));

        Memory hiddenFavorite = persistMemoryForPagination(
                author, "Favorita que ficou privada",
                PrivacyTypes.PRIVATE, false, start.plusDays(1)
        );
        favoriteOwner.getFavorites().add(hiddenFavorite);

        persistMemoryForPagination(author, "Memória não favoritada",
                PrivacyTypes.PUBLIC, false, start.plusDays(1));

        userRepository.saveAndFlush(favoriteOwner);
        flushAndClear();

        MvcTestResult firstPage = assertMemoryPage(
                viewer, "/memories/me/favorites", 0, expectedIds.size(),
                expectedIds.subList(0, MEMORY_PAGE_SIZE)
        );

        assertThat(firstPage).bodyJson()
                .extractingPath("$.content[*].favorited")
                .asArray()
                .hasSize(MEMORY_PAGE_SIZE)
                .allMatch(Boolean.TRUE::equals);

        MvcTestResult secondPage = assertMemoryPage(
                viewer, "/memories/me/favorites", 1, expectedIds.size(),
                expectedIds.subList(MEMORY_PAGE_SIZE, expectedIds.size())
        );

        assertThat(secondPage).bodyJson()
                .extractingPath("$.content[0].favorited")
                .isEqualTo(true);

        assertMemoryPage(viewer, "/memories/me/favorites", 2,
                expectedIds.size(), List.of());
    }

    @Test
    void shouldPaginateOnlyOwnPinnedMemories()
            throws Exception {
        AuthenticatedUser owner = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser anotherUser = createUser(PrivacyTypes.PUBLIC);

        User author = userRepository.findById(owner.uuid()).orElseThrow();
        User other = userRepository.findById(anotherUser.uuid()).orElseThrow();

        LocalDateTime start = LocalDateTime.now().minusDays(2);

        List<UUID> expectedIds = persistOrderedMemories(
                author, MEMORY_PAGE_SIZE + 1, PrivacyTypes.PUBLIC,
                true, start
        );

        persistMemoryForPagination(author, "Memória não fixada",
                PrivacyTypes.PUBLIC, false, start.plusDays(1));

        persistMemoryForPagination(other, "Memória fixada de outro usuário",
                PrivacyTypes.PUBLIC, true, start.plusDays(1));

        flushAndClear();

        MvcTestResult firstPage = assertMemoryPage(
                owner, "/memories/me/pinned", 0, expectedIds.size(),
                expectedIds.subList(0, MEMORY_PAGE_SIZE)
        );

        assertThat(firstPage).bodyJson()
                .extractingPath("$.content[*].pinned")
                .asArray()
                .hasSize(MEMORY_PAGE_SIZE)
                .allMatch(Boolean.TRUE::equals);

        MvcTestResult secondPage = assertMemoryPage(
                owner, "/memories/me/pinned", 1, expectedIds.size(),
                expectedIds.subList(MEMORY_PAGE_SIZE, expectedIds.size())
        );

        assertThat(secondPage).bodyJson()
                .extractingPath("$.content[0].pinned")
                .isEqualTo(true);

        assertMemoryPage(owner, "/memories/me/pinned", 2,
                expectedIds.size(), List.of());
    }

    @Test
    void shouldUpdateAndPersistMemory() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("title", "Memória atualizada")
                .param("description", "Descrição atualizada")
                .param("visibility", "PRIVATE")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.title")
                .isEqualTo("Memória atualizada");

        assertThat(result).bodyJson()
                .extractingPath("$.description")
                .isEqualTo("Descrição atualizada");

        assertThat(result).bodyJson()
                .extractingPath("$.visibility")
                .isEqualTo("PRIVATE");

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getTitle())
                .isEqualTo("Memória atualizada");

        assertThat(memory.getDescription())
                .isEqualTo("Descrição atualizada");

        assertThat(memory.getVisibility())
                .isEqualTo(PrivacyTypes.PRIVATE);

        assertThat(memory.getPhoto())
                .isEqualTo(PHOTO_KEY);

        assertThat(memory.getUser().getUuid())
                .isEqualTo(author.uuid());
    }

    @Test
    void shouldPartiallyUpdateMemoryWithoutChangingOtherFields()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("title", "Novo título")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getTitle())
                .isEqualTo("Novo título");

        assertThat(memory.getDescription())
                .isEqualTo(DESCRIPTION);

        assertThat(memory.getVisibility())
                .isEqualTo(PrivacyTypes.PUBLIC);

        assertThat(memory.getPhoto())
                .isEqualTo(PHOTO_KEY);

        verify(s3Service, times(1))
                .uploadMemoryPicture(any(MultipartFile.class));
    }

    @Test
    void shouldReplaceMemoryPhoto() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        String newPhotoKey = "memories/new-photo.jpg";
        String newPhotoUrl = "https://example.com/new-photo.jpg";

        when(s3Service.uploadMemoryPicture(any(MultipartFile.class)))
                .thenReturn(newPhotoKey);

        when(s3Service.generatePresignedUrl(newPhotoKey))
                .thenReturn(newPhotoUrl);

        MockMultipartFile newPhoto = new MockMultipartFile(
                "photo",
                "new-photo.jpg",
                MediaType.IMAGE_JPEG_VALUE,
                new byte[]{4, 5, 6}
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .file(newPhoto)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.photo")
                .isEqualTo(newPhotoUrl);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getPhoto())
                .isEqualTo(newPhotoKey);

        assertThat(memory.getTitle())
                .isEqualTo(TITLE);

        assertThat(memory.getDescription())
                .isEqualTo(DESCRIPTION);

        verify(s3Service, times(2))
                .uploadMemoryPicture(any(MultipartFile.class));
    }

    @Test
    void shouldRejectUpdateWithInvalidTitle() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("title", "")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getTitle()).isEqualTo(TITLE);

    }

    @Test
    void shouldRejectUpdatingAnotherUsersMemory()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("title", "Alteração não autorizada")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getTitle()).isEqualTo(TITLE);
    }

    @Test
    void shouldReturnNotFoundWhenUpdatingNonexistentMemory()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", UUID.randomUUID())
                .multipart()
                .param("title", "Novo título")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRejectUnauthenticatedMemoryUpdate() {
        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", UUID.randomUUID())
                .multipart()
                .param("title", "Novo título")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldDeleteMemoryAndRemoveItFromDatabase()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.delete()
                .uri("/memories/me/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();

        assertThat(repository.existsById(memoryID)).isFalse();

        MvcTestResult findResult = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(findResult).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRemoveDeletedMemoryFromFeeds() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        followUser(viewer, author);

        MvcTestResult deleteResult = mockMvc.delete()
                .uri("/memories/me/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(deleteResult).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();

        MvcTestResult forYouResult = mockMvc.get()
                .uri("/memories/for-you")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(forYouResult).hasStatus(HttpStatus.OK);
        assertEmptyMemoryPage(forYouResult);

        MvcTestResult followingResult = mockMvc.get()
                .uri("/memories/following")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(followingResult).hasStatus(HttpStatus.OK);
        assertEmptyMemoryPage(followingResult);

        MvcTestResult ownMemoriesResult = mockMvc.get()
                .uri("/memories/me")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(ownMemoriesResult).hasStatus(HttpStatus.OK);
        assertEmptyMemoryPage(ownMemoriesResult);
    }

    @Test
    void shouldRejectDeletingAnotherUsersMemory()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.delete()
                .uri("/memories/me/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        flushAndClear();

        assertThat(repository.existsById(memoryID)).isTrue();
    }

    @Test
    void shouldReturnNotFoundWhenDeletingNonexistentMemory()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        MvcTestResult result = mockMvc.delete()
                .uri("/memories/me/{memoryID}", UUID.randomUUID())
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRejectUnauthenticatedMemoryDeletion() {
        MvcTestResult result = mockMvc.delete()
                .uri("/memories/me/{memoryID}", UUID.randomUUID())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldLikeAndUnlikeMemorySuccessfully() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult likeResult = mockMvc.post()
                .uri("/memories/like/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(likeResult).hasStatus(HttpStatus.OK);

        assertThat(likeResult).bodyJson()
                .extractingPath("$.liked")
                .isEqualTo(true);

        assertThat(likeResult).bodyJson()
                .extractingPath("$.likesCount")
                .isEqualTo(1);

        flushAndClear();

        Memory likedMemory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(likedMemory.getLikes())
                .extracting(User::getUuid)
                .containsExactly(viewer.uuid());

        MvcTestResult unlikeResult = mockMvc.post()
                .uri("/memories/unlike/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(unlikeResult).hasStatus(HttpStatus.OK);

        assertThat(unlikeResult).bodyJson()
                .extractingPath("$.liked")
                .isEqualTo(false);

        assertThat(unlikeResult).bodyJson()
                .extractingPath("$.likesCount")
                .isEqualTo(0);

        flushAndClear();

        Memory unlikedMemory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(unlikedMemory.getLikes()).isEmpty();
    }

    @Test
    void shouldNotDuplicateLikes() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        for (int i = 0; i < 2; i++) {
            MvcTestResult result = mockMvc.post()
                    .uri("/memories/like/{memoryID}", memoryID)
                    .header("Authorization", "Bearer " + viewer.token())
                    .exchange();

            assertThat(result).hasStatus(HttpStatus.OK);

            assertThat(result).bodyJson()
                    .extractingPath("$.likesCount")
                    .isEqualTo(1);

            flushAndClear();
        }

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getLikes())
                .extracting(User::getUuid)
                .containsExactly(viewer.uuid());
    }

    @Test
    void shouldReturnCorrectLikeCountAndViewerState()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser firstViewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser secondViewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult likeResult = mockMvc.post()
                .uri("/memories/like/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + firstViewer.token())
                .exchange();

        assertThat(likeResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult firstViewerResult = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + firstViewer.token())
                .exchange();

        assertThat(firstViewerResult).hasStatus(HttpStatus.OK);

        assertThat(firstViewerResult).bodyJson()
                .extractingPath("$.liked")
                .isEqualTo(true);

        assertThat(firstViewerResult).bodyJson()
                .extractingPath("$.likesCount")
                .isEqualTo(1);

        MvcTestResult secondViewerResult = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + secondViewer.token())
                .exchange();

        assertThat(secondViewerResult).hasStatus(HttpStatus.OK);

        assertThat(secondViewerResult).bodyJson()
                .extractingPath("$.liked")
                .isEqualTo(false);

        assertThat(secondViewerResult).bodyJson()
                .extractingPath("$.likesCount")
                .isEqualTo(1);

        MvcTestResult secondLikeResult = mockMvc.post()
                .uri("/memories/like/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + secondViewer.token())
                .exchange();

        assertThat(secondLikeResult).hasStatus(HttpStatus.OK);

        assertThat(secondLikeResult).bodyJson()
                .extractingPath("$.likesCount")
                .isEqualTo(2);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getLikes())
                .extracting(User::getUuid)
                .containsExactlyInAnyOrder(
                        firstViewer.uuid(),
                        secondViewer.uuid()
                );
    }

    @Test
    void shouldRejectLikingInaccessibleMemory() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PRIVATE
        );

        MvcTestResult result = mockMvc.post()
                .uri("/memories/like/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getLikes()).isEmpty();
    }

    @Test
    void shouldRejectUnauthenticatedLikeAndUnlike() {
        UUID memoryID = UUID.randomUUID();

        MvcTestResult likeResult = mockMvc.post()
                .uri("/memories/like/{memoryID}", memoryID)
                .exchange();

        assertThat(likeResult).hasStatus(HttpStatus.UNAUTHORIZED);

        MvcTestResult unlikeResult = mockMvc.post()
                .uri("/memories/unlike/{memoryID}", memoryID)
                .exchange();

        assertThat(unlikeResult).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldAutumnHypeAndUndoHypeSuccessfully() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult hypeResult = mockMvc.post()
                .uri("/memories/autumn-hype/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(hypeResult).hasStatus(HttpStatus.OK);

        assertThat(hypeResult).bodyJson()
                .extractingPath("$.autumnHyped")
                .isEqualTo(true);

        assertThat(hypeResult).bodyJson()
                .extractingPath("$.autumnHypesCount")
                .isEqualTo(1);

        flushAndClear();

        Memory hypedMemory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(hypedMemory.getAutumnHypes())
                .extracting(User::getUuid)
                .containsExactly(viewer.uuid());

        MvcTestResult undoResult = mockMvc.post()
                .uri("/memories/undo-hype/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(undoResult).hasStatus(HttpStatus.OK);

        assertThat(undoResult).bodyJson()
                .extractingPath("$.autumnHyped")
                .isEqualTo(false);

        assertThat(undoResult).bodyJson()
                .extractingPath("$.autumnHypesCount")
                .isEqualTo(0);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getAutumnHypes()).isEmpty();
    }

    @Test
    void shouldNotDuplicateAutumnHypes() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        for (int i = 0; i < 2; i++) {
            MvcTestResult result = mockMvc.post()
                    .uri("/memories/autumn-hype/{memoryID}", memoryID)
                    .header("Authorization", "Bearer " + viewer.token())
                    .exchange();

            assertThat(result).hasStatus(HttpStatus.OK);

            assertThat(result).bodyJson()
                    .extractingPath("$.autumnHypesCount")
                    .isEqualTo(1);

            flushAndClear();
        }

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getAutumnHypes())
                .extracting(User::getUuid)
                .containsExactly(viewer.uuid());
    }

    @Test
    void shouldReturnCorrectAutumnHypeCountAndViewerState()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser firstViewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser secondViewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult hypeResult = mockMvc.post()
                .uri("/memories/autumn-hype/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + firstViewer.token())
                .exchange();

        assertThat(hypeResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult firstViewerResult = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + firstViewer.token())
                .exchange();

        assertThat(firstViewerResult).hasStatus(HttpStatus.OK);

        assertThat(firstViewerResult).bodyJson()
                .extractingPath("$.autumnHyped")
                .isEqualTo(true);

        assertThat(firstViewerResult).bodyJson()
                .extractingPath("$.autumnHypesCount")
                .isEqualTo(1);

        MvcTestResult secondViewerResult = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + secondViewer.token())
                .exchange();

        assertThat(secondViewerResult).hasStatus(HttpStatus.OK);

        assertThat(secondViewerResult).bodyJson()
                .extractingPath("$.autumnHyped")
                .isEqualTo(false);

        assertThat(secondViewerResult).bodyJson()
                .extractingPath("$.autumnHypesCount")
                .isEqualTo(1);

        MvcTestResult secondHypeResult = mockMvc.post()
                .uri("/memories/autumn-hype/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + secondViewer.token())
                .exchange();

        assertThat(secondHypeResult).hasStatus(HttpStatus.OK);

        assertThat(secondHypeResult).bodyJson()
                .extractingPath("$.autumnHypesCount")
                .isEqualTo(2);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getAutumnHypes())
                .extracting(User::getUuid)
                .containsExactlyInAnyOrder(
                        firstViewer.uuid(),
                        secondViewer.uuid()
                );
    }

    @Test
    void shouldRejectAutumnHypeOnInaccessibleMemory()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.post()
                .uri("/memories/autumn-hype/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getAutumnHypes()).isEmpty();
    }

    @Test
    void shouldKeepLikesAndAutumnHypesIndependent()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult likeResult = mockMvc.post()
                .uri("/memories/like/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(likeResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult hypeResult = mockMvc.post()
                .uri("/memories/autumn-hype/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(hypeResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult unlikeResult = mockMvc.post()
                .uri("/memories/unlike/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(unlikeResult).hasStatus(HttpStatus.OK);

        assertThat(unlikeResult).bodyJson()
                .extractingPath("$.liked")
                .isEqualTo(false);

        assertThat(unlikeResult).bodyJson()
                .extractingPath("$.autumnHyped")
                .isEqualTo(true);

        assertThat(unlikeResult).bodyJson()
                .extractingPath("$.likesCount")
                .isEqualTo(0);

        assertThat(unlikeResult).bodyJson()
                .extractingPath("$.autumnHypesCount")
                .isEqualTo(1);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getLikes()).isEmpty();

        assertThat(memory.getAutumnHypes())
                .extracting(User::getUuid)
                .containsExactly(viewer.uuid());
    }

    @Test
    void shouldRejectUnauthenticatedAutumnHypeAndUndo() {
        UUID memoryID = UUID.randomUUID();

        MvcTestResult hypeResult = mockMvc.post()
                .uri("/memories/autumn-hype/{memoryID}", memoryID)
                .exchange();

        assertThat(hypeResult).hasStatus(HttpStatus.UNAUTHORIZED);

        MvcTestResult undoResult = mockMvc.post()
                .uri("/memories/undo-hype/{memoryID}", memoryID)
                .exchange();

        assertThat(undoResult).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldFavoriteAndUnfavoriteMemorySuccessfully()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult favoriteResult = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(favoriteResult).hasStatus(HttpStatus.OK);

        assertThat(favoriteResult).bodyJson()
                .extractingPath("$.favorited")
                .isEqualTo(true);

        flushAndClear();

        assertThat(userRepository.findFavoriteIds(viewer.uuid()))
                .containsExactly(memoryID);

        MvcTestResult unfavoriteResult = mockMvc.post()
                .uri("/memories/unfavorite/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(unfavoriteResult).hasStatus(HttpStatus.OK);

        assertThat(unfavoriteResult).bodyJson()
                .extractingPath("$.favorited")
                .isEqualTo(false);

        flushAndClear();

        assertThat(userRepository.findFavoriteIds(viewer.uuid()))
                .isEmpty();

        assertThat(repository.existsById(memoryID)).isTrue();
    }

    @Test
    void shouldNotDuplicateFavoriteMemories() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        for (int i = 0; i < 2; i++) {
            MvcTestResult result = mockMvc.post()
                    .uri("/memories/favorite/{memoryID}", memoryID)
                    .header("Authorization", "Bearer " + viewer.token())
                    .exchange();

            assertThat(result).hasStatus(HttpStatus.OK);

            assertThat(result).bodyJson()
                    .extractingPath("$.favorited")
                    .isEqualTo(true);

            flushAndClear();
        }

        assertThat(userRepository.findFavoriteIds(viewer.uuid()))
                .containsExactly(memoryID);
    }

    @Test
    void shouldRejectFavoritingInaccessibleMemory()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PRIVATE
        );

        MvcTestResult result = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        flushAndClear();

        assertThat(userRepository.findFavoriteIds(viewer.uuid()))
                .isEmpty();
    }

    @Test
    void shouldReturnOnlyAuthenticatedUsersFavoriteMemories()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser firstViewer = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser secondViewer = createUser(PrivacyTypes.PUBLIC);

        UUID firstMemoryID = publishMemory(
                author, "Primeira memória", PrivacyTypes.PUBLIC
        );

        UUID secondMemoryID = publishMemory(
                author, "Segunda memória", PrivacyTypes.PUBLIC
        );

        MvcTestResult firstFavorite = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", firstMemoryID)
                .header("Authorization", "Bearer " + firstViewer.token())
                .exchange();

        assertThat(firstFavorite).hasStatus(HttpStatus.OK);

        MvcTestResult secondFavorite = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", secondMemoryID)
                .header("Authorization", "Bearer " + secondViewer.token())
                .exchange();

        assertThat(secondFavorite).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult firstResult = mockMvc.get()
                .uri("/memories/me/favorites")
                .header("Authorization", "Bearer " + firstViewer.token())
                .exchange();

        assertThat(firstResult).hasStatus(HttpStatus.OK);

        assertThat(firstResult).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(firstMemoryID.toString());

        assertThat(firstResult).bodyJson()
                .extractingPath("$.content[0].favorited")
                .isEqualTo(true);

        MvcTestResult secondResult = mockMvc.get()
                .uri("/memories/me/favorites")
                .header("Authorization", "Bearer " + secondViewer.token())
                .exchange();

        assertThat(secondResult).hasStatus(HttpStatus.OK);

        assertThat(secondResult).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(secondMemoryID.toString());

        assertMemoryPageMetadata(firstResult, 0, 1);
        assertMemoryPageMetadata(secondResult, 0, 1);
    }

    @Test
    void shouldHideFavoriteMemoryAfterVisibilityBecomesPrivate()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult favoriteResult = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(favoriteResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult updateResult = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("visibility", "PRIVATE")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(updateResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/favorites")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertEmptyMemoryPage(result);
    }

    @Test
    void shouldHideFavoriteMemoryAfterUnfollowingPrivateAuthor()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PRIVATE);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        followUser(viewer, author);
        acceptFollowRequest(viewer, author);

        MvcTestResult favoriteResult = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(favoriteResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult unfollowResult = mockMvc.post()
                .uri("/users/{id}/unfollow", author.uuid())
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(unfollowResult).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/favorites")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertEmptyMemoryPage(result);
    }

    @Test
    void shouldReturnEmptyFavoritesAfterUnfavorite()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult favoriteResult = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(favoriteResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult unfavoriteResult = mockMvc.post()
                .uri("/memories/unfavorite/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(unfavoriteResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/favorites")
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertEmptyMemoryPage(result);
    }

    @Test
    void shouldRejectUnauthenticatedFavoriteOperations() {
        UUID memoryID = UUID.randomUUID();

        MvcTestResult favoriteResult = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", memoryID)
                .exchange();

        assertThat(favoriteResult).hasStatus(HttpStatus.UNAUTHORIZED);

        MvcTestResult unfavoriteResult = mockMvc.post()
                .uri("/memories/unfavorite/{memoryID}", memoryID)
                .exchange();

        assertThat(unfavoriteResult).hasStatus(HttpStatus.UNAUTHORIZED);

        MvcTestResult favoritesResult = mockMvc.get()
                .uri("/memories/me/favorites")
                .exchange();

        assertThat(favoritesResult).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldPinAndUnpinMemorySuccessfully() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult pinResult = mockMvc.post()
                .uri("/memories/pin/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(pinResult).hasStatus(HttpStatus.OK);

        assertThat(pinResult).bodyJson()
                .extractingPath("$.pinned")
                .isEqualTo(true);

        flushAndClear();

        Memory pinnedMemory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(pinnedMemory.isPinned()).isTrue();

        MvcTestResult unpinResult = mockMvc.post()
                .uri("/memories/unpin/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(unpinResult).hasStatus(HttpStatus.OK);

        assertThat(unpinResult).bodyJson()
                .extractingPath("$.pinned")
                .isEqualTo(false);

        flushAndClear();

        Memory unpinnedMemory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(unpinnedMemory.isPinned()).isFalse();
    }

    @Test
    void shouldReturnOnlyOwnPinnedMemories() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser anotherUser = createUser(PrivacyTypes.PUBLIC);

        UUID publicMemoryID = publishMemory(
                author, "Memória pública", PrivacyTypes.PUBLIC
        );

        UUID privateMemoryID = publishMemory(
                author, "Memória privada", PrivacyTypes.PRIVATE
        );

        publishMemory(
                author, "Memória não fixada", PrivacyTypes.PUBLIC
        );

        UUID anotherMemoryID = publishMemory(
                anotherUser, "Outra memória", PrivacyTypes.PUBLIC
        );

        MvcTestResult firstPin = mockMvc.post()
                .uri("/memories/pin/{memoryID}", publicMemoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(firstPin).hasStatus(HttpStatus.OK);

        MvcTestResult secondPin = mockMvc.post()
                .uri("/memories/pin/{memoryID}", privateMemoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(secondPin).hasStatus(HttpStatus.OK);

        MvcTestResult anotherPin = mockMvc.post()
                .uri("/memories/pin/{memoryID}", anotherMemoryID)
                .header("Authorization", "Bearer " + anotherUser.token())
                .exchange();

        assertThat(anotherPin).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/pinned")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactlyInAnyOrder(
                        publicMemoryID.toString(),
                        privateMemoryID.toString()
                );

        assertMemoryPageMetadata(result, 0, 2);
    }

    @Test
    void shouldRejectPinningAnotherUsersMemory()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.post()
                .uri("/memories/pin/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.isPinned()).isFalse();
    }

    @Test
    void shouldRejectUnpinningAnotherUsersMemory()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult pinResult = mockMvc.post()
                .uri("/memories/pin/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(pinResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult result = mockMvc.post()
                .uri("/memories/unpin/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.isPinned()).isTrue();
    }

    @Test
    void shouldReturnEmptyPinnedMemoriesAfterUnpin()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult pinResult = mockMvc.post()
                .uri("/memories/pin/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(pinResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult unpinResult = mockMvc.post()
                .uri("/memories/unpin/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(unpinResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/pinned")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertEmptyMemoryPage(result);

        assertThat(repository.existsById(memoryID)).isTrue();
    }

    @Test
    void shouldKeepFavoriteAndPinnedStatesIndependent()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                author, TITLE, PrivacyTypes.PUBLIC
        );

        MvcTestResult favoriteResult = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(favoriteResult).hasStatus(HttpStatus.OK);

        flushAndClear();

        MvcTestResult pinResult = mockMvc.post()
                .uri("/memories/pin/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(pinResult).hasStatus(HttpStatus.OK);

        assertThat(pinResult).bodyJson()
                .extractingPath("$.pinned")
                .isEqualTo(true);

        assertThat(pinResult).bodyJson()
                .extractingPath("$.favorited")
                .isEqualTo(true);

        flushAndClear();

        MvcTestResult pinnedResult = mockMvc.get()
                .uri("/memories/me/pinned")
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(pinnedResult).hasStatus(HttpStatus.OK);

        assertThat(pinnedResult).bodyJson()
                .extractingPath("$.content[0].favorited")
                .isEqualTo(true);

        MvcTestResult unfavoriteResult = mockMvc.post()
                .uri("/memories/unfavorite/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(unfavoriteResult).hasStatus(HttpStatus.OK);

        assertThat(unfavoriteResult).bodyJson()
                .extractingPath("$.favorited")
                .isEqualTo(false);

        assertThat(unfavoriteResult).bodyJson()
                .extractingPath("$.pinned")
                .isEqualTo(true);

        flushAndClear();

        Memory memory = repository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.isPinned()).isTrue();

        assertThat(userRepository.findFavoriteIds(author.uuid()))
                .isEmpty();

        assertMemoryPageMetadata(pinnedResult, 0, 1);
    }

    @Test
    void shouldRejectUnauthenticatedPinOperations() {
        UUID memoryID = UUID.randomUUID();

        MvcTestResult pinResult = mockMvc.post()
                .uri("/memories/pin/{memoryID}", memoryID)
                .exchange();

        assertThat(pinResult).hasStatus(HttpStatus.UNAUTHORIZED);

        MvcTestResult unpinResult = mockMvc.post()
                .uri("/memories/unpin/{memoryID}", memoryID)
                .exchange();

        assertThat(unpinResult).hasStatus(HttpStatus.UNAUTHORIZED);

        MvcTestResult pinnedResult = mockMvc.get()
                .uri("/memories/me/pinned")
                .exchange();

        assertThat(pinnedResult).hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
