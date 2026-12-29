package com.memoriumm.integration;

import com.memoriumm.dtos.CreateUserDTO;
import com.memoriumm.dtos.LoginRequestDTO;
import com.memoriumm.dtos.CreateCommentDTO;
import com.memoriumm.dtos.UpdateCommentDTO;
import com.memoriumm.entities.Comment;
import com.memoriumm.entities.Memory;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.repositories.CommentRepository;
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
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "app.frontend-url=http://localhost:5173")
@AutoConfigureMockMvc
@Testcontainers
@Transactional
class CommentIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16");

    @Autowired
    private MockMvcTester mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CommentRepository repository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MemoryRepository memoryRepository;

    @Autowired
    private FollowRequestRepository followRequestRepository;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private S3Service s3Service;

    @MockitoBean
    private EmailService emailService;

    private static final String TEXT =
            "Uma memória maravilhosa!";

    private static final String UPDATED_TEXT =
            "Uma lembrança especial!";

    private static final String PASSWORD =
            "Password123#";

    private static final String PHOTO_KEY =
            "memories/test-photo.jpg";

    private static final String PHOTO_URL =
            "https://example.com/photo.jpg";

    private record AuthenticatedUser(
            UUID uuid,
            String username,
            String token
    ) {}

    @BeforeEach
    void setUp() {
        when(s3Service.uploadMemoryPicture(
                any(MultipartFile.class)
        )).thenReturn(PHOTO_KEY);

        when(s3Service.generatePresignedUrl(PHOTO_KEY))
                .thenReturn(PHOTO_URL);
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private AuthenticatedUser createUser(
            PrivacyTypes privacy
    ) throws Exception {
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

        MvcTestResult signupResult = mockMvc.post()
                .uri("/users/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(signupResult)
                .hasStatus(HttpStatus.CREATED);

        // Fixture de conta verificada: estes testes são de comentários,
        // não do fluxo de confirmação de e-mail.
        User registeredUser = userRepository.findByEmailOrUsername(
                dto.email(), dto.username()
        ).orElseThrow();

        registeredUser.setEmailVerified(true);
        userRepository.saveAndFlush(registeredUser);
        entityManager.clear();

        LoginRequestDTO loginDTO = new LoginRequestDTO(
                dto.email(), dto.password()
        );

        MvcTestResult loginResult = mockMvc.post()
                .uri("/users/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginDTO))
                .exchange();

        assertThat(loginResult)
                .hasStatus(HttpStatus.OK);

        String token = objectMapper.readTree(
                loginResult.getResponse().getContentAsString()
        ).get("accessToken").asText();

        User user = userRepository.findByEmailOrUsername(
                dto.email(), dto.username()
        ).orElseThrow();

        return new AuthenticatedUser(
                user.getUuid(),
                user.getUsername(),
                token
        );
    }

    private UUID publishMemory(
            AuthenticatedUser author,
            PrivacyTypes visibility
    ) throws Exception {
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

    private UUID publishComment(
            AuthenticatedUser author,
            UUID memoryID,
            String text
    ) throws Exception {
        CreateCommentDTO dto = new CreateCommentDTO(text);

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        UUID commentID = UUID.fromString(
                objectMapper.readTree(
                        result.getResponse().getContentAsString()
                ).get("uuid").asText()
        );

        flushAndClear();

        return commentID;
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
            AuthenticatedUser recipient,
            AuthenticatedUser requester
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
                .uri(
                        "/users/me/follow-requests/{requestId}/accept",
                        requestID
                )
                .header("Authorization", "Bearer " + recipient.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();
    }

    @Test
    void contextLoads() {
    }

    @Test
    void shouldPublishAndPersistComment() throws Exception {
        AuthenticatedUser memoryOwner =
                createUser(PrivacyTypes.PUBLIC);

        AuthenticatedUser commentAuthor =
                createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                memoryOwner, PrivacyTypes.PUBLIC
        );

        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header(
                        "Authorization",
                        "Bearer " + commentAuthor.token()
                )
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        assertThat(result).bodyJson()
                .extractingPath("$.text")
                .isEqualTo(TEXT);

        assertThat(result).bodyJson()
                .extractingPath("$.memoryID")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.author.uuid")
                .isEqualTo(commentAuthor.uuid().toString());

        assertThat(result).bodyJson()
                .extractingPath("$.author.username")
                .isEqualTo(commentAuthor.username());

        assertThat(result).bodyJson()
                .extractingPath("$.createdAt")
                .isNotNull();

        UUID commentID = UUID.fromString(
                objectMapper.readTree(
                        result.getResponse().getContentAsString()
                ).get("uuid").asText()
        );

        flushAndClear();

        Comment persistedComment = repository.findById(commentID)
                .orElseThrow();

        assertThat(persistedComment.getText()).isEqualTo(TEXT);

        assertThat(persistedComment.getUser().getUuid())
                .isEqualTo(commentAuthor.uuid());

        assertThat(persistedComment.getMemory().getUuid())
                .isEqualTo(memoryID);

        assertThat(persistedComment.getCreatedAt()).isNotNull();

        assertThat(memoryRepository.findById(memoryID)
                .orElseThrow()
                .getComments())
                .extracting(Comment::getUuid)
                .containsExactly(commentID);
    }

    @Test
    void shouldPublishCommentOnOwnPrivateMemory()
            throws Exception {
        AuthenticatedUser user =
                createUser(PrivacyTypes.PRIVATE);

        UUID memoryID = publishMemory(
                user, PrivacyTypes.PRIVATE
        );

        UUID commentID = publishComment(
                user, memoryID, TEXT
        );

        Comment comment = repository.findById(commentID)
                .orElseThrow();

        assertThat(comment.getUser().getUuid())
                .isEqualTo(user.uuid());

        assertThat(comment.getMemory().getUuid())
                .isEqualTo(memoryID);
    }

    @Test
    void shouldPublishCommentWithMaximumAllowedLength()
            throws Exception {
        AuthenticatedUser user =
                createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                user, PrivacyTypes.PUBLIC
        );

        String text = "a".repeat(500);

        UUID commentID = publishComment(
                user, memoryID, text
        );

        assertThat(repository.findById(commentID)
                .orElseThrow()
                .getText())
                .hasSize(500)
                .isEqualTo(text);
    }

    @Test
    void shouldRejectPublishingCommentOnAnotherUsersPrivateMemory()
            throws Exception {
        AuthenticatedUser owner =
                createUser(PrivacyTypes.PUBLIC);

        AuthenticatedUser viewer =
                createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                owner, PrivacyTypes.PRIVATE
        );

        long initialCount = repository.count();

        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        flushAndClear();

        assertThat(repository.count()).isEqualTo(initialCount);
    }

    @Test
    void shouldAllowCommentOnPrivateAccountsMemoryOnlyAfterFollowApproval()
            throws Exception {
        AuthenticatedUser owner =
                createUser(PrivacyTypes.PRIVATE);

        AuthenticatedUser viewer =
                createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                owner, PrivacyTypes.PUBLIC
        );

        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        MvcTestResult beforeFollowing = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(beforeFollowing)
                .hasStatus(HttpStatus.NOT_FOUND);

        followUser(viewer, owner);

        MvcTestResult pendingRequest = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(pendingRequest)
                .hasStatus(HttpStatus.NOT_FOUND);

        acceptFollowRequest(owner, viewer);

        UUID commentID = publishComment(
                viewer, memoryID, TEXT
        );

        assertThat(repository.findById(commentID)
                .orElseThrow()
                .getUser()
                .getUuid())
                .isEqualTo(viewer.uuid());
    }

    @Test
    void shouldRejectPublishingCommentOnNonexistentMemory()
            throws Exception {
        AuthenticatedUser user =
                createUser(PrivacyTypes.PUBLIC);

        long initialCount = repository.count();

        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        MvcTestResult result = mockMvc.post()
                .uri(
                        "/comments/publish/{memoryID}",
                        UUID.randomUUID()
                )
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        flushAndClear();

        assertThat(repository.count()).isEqualTo(initialCount);
    }

    @Test
    void shouldRejectInvalidCommentWithoutPersisting()
            throws Exception {
        AuthenticatedUser user =
                createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                user, PrivacyTypes.PUBLIC
        );

        long initialCount = repository.count();

        CreateCommentDTO dto = new CreateCommentDTO("   ");

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        flushAndClear();

        assertThat(repository.count()).isEqualTo(initialCount);
    }

    @Test
    void shouldRejectUnauthenticatedCommentPublication()
            throws Exception {
        AuthenticatedUser user =
                createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                user, PrivacyTypes.PUBLIC
        );

        long initialCount = repository.count();

        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(repository.count()).isEqualTo(initialCount);
    }

    @Test
    void shouldReturnOnlyCommentsBelongingToRequestedMemory()
            throws Exception {
        AuthenticatedUser owner =
                createUser(PrivacyTypes.PUBLIC);

        AuthenticatedUser viewer =
                createUser(PrivacyTypes.PUBLIC);

        UUID firstMemoryID = publishMemory(
                owner, PrivacyTypes.PUBLIC
        );

        UUID secondMemoryID = publishMemory(
                owner, PrivacyTypes.PUBLIC
        );

        UUID firstCommentID = publishComment(
                owner, firstMemoryID, TEXT
        );

        UUID secondCommentID = publishComment(
                viewer, firstMemoryID, UPDATED_TEXT
        );

        UUID unrelatedCommentID = publishComment(
                viewer, secondMemoryID, "Outro comentário"
        );

        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}", firstMemoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactlyInAnyOrder(
                        firstCommentID.toString(),
                        secondCommentID.toString()
                )
                .doesNotContain(unrelatedCommentID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].text")
                .asArray()
                .containsExactlyInAnyOrder(TEXT, UPDATED_TEXT);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].author.uuid")
                .asArray()
                .containsExactlyInAnyOrder(
                        owner.uuid().toString(),
                        viewer.uuid().toString()
                );

        assertThat(result).bodyJson()
                .extractingPath("$.page.number")
                .isEqualTo(0);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalElements")
                .isEqualTo(2);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalPages")
                .isEqualTo(1);
    }

    @Test
    void shouldReturnEmptyPageWhenMemoryHasNoComments()
            throws Exception {
        AuthenticatedUser user =
                createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                user, PrivacyTypes.PUBLIC
        );

        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content")
                .asArray()
                .isEmpty();

        assertThat(result).bodyJson()
                .extractingPath("$.page.number")
                .isEqualTo(0);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalElements")
                .isEqualTo(0);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalPages")
                .isEqualTo(0);
    }

    @Test
    void shouldPaginateCommentsInChronologicalOrderWithoutDuplicates()
            throws Exception {

        AuthenticatedUser owner = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(owner, PrivacyTypes.PUBLIC);
        UUID unrelatedMemoryID = publishMemory(owner, PrivacyTypes.PUBLIC);

        MvcTestResult emptyPage = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(emptyPage).hasStatus(HttpStatus.OK);

        int pageSize = objectMapper.readTree(
                emptyPage.getResponse().getContentAsString()
        ).path("page").path("size").asInt();

        assertThat(pageSize).isBetween(1, 50);

        User author = userRepository.findById(owner.uuid())
                .orElseThrow();

        Memory memory = memoryRepository.findById(memoryID)
                .orElseThrow();

        LocalDateTime start = LocalDateTime.now().minusDays(1);
        List<Comment> comments = new ArrayList<>();

        for (int i = 0; i <= pageSize; i++) {
            Comment comment = new Comment();
            comment.setUser(author);
            comment.setMemory(memory);
            comment.setText("Comentário " + i);
            comment.setCreatedAt(start.plusSeconds(i));
            comments.add(comment);
        }

        List<UUID> commentIds = repository.saveAllAndFlush(comments)
                .stream()
                .map(Comment::getUuid)
                .toList();

        flushAndClear();

        UUID unrelatedCommentID = publishComment(
                viewer, unrelatedMemoryID, "Outro comentário"
        );

        List<String> expectedIds = repository.findAllById(commentIds)
                .stream()
                .sorted(Comparator.comparing(Comment::getCreatedAt)
                        .thenComparing(comment -> comment.getUuid().toString()))
                .map(comment -> comment.getUuid().toString())
                .toList();

        assertThat(expectedIds).hasSize(pageSize + 1);

        MvcTestResult firstPage = mockMvc.get()
                .uri("/comments/memory/{memoryID}?page=0", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(firstPage).hasStatus(HttpStatus.OK);

        assertThat(firstPage).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactlyElementsOf(expectedIds.subList(0, pageSize))
                .doesNotContain(unrelatedCommentID.toString());

        assertThat(firstPage).bodyJson()
                .extractingPath("$.page.number")
                .isEqualTo(0);

        assertThat(firstPage).bodyJson()
                .extractingPath("$.page.size")
                .isEqualTo(pageSize);

        assertThat(firstPage).bodyJson()
                .extractingPath("$.page.totalElements")
                .isEqualTo(pageSize + 1);

        assertThat(firstPage).bodyJson()
                .extractingPath("$.page.totalPages")
                .isEqualTo(2);

        MvcTestResult secondPage = mockMvc.get()
                .uri("/comments/memory/{memoryID}?page=1", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(secondPage).hasStatus(HttpStatus.OK);

        assertThat(secondPage).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(expectedIds.getLast())
                .doesNotContain(unrelatedCommentID.toString());

        assertThat(secondPage).bodyJson()
                .extractingPath("$.page.number")
                .isEqualTo(1);

        assertThat(secondPage).bodyJson()
                .extractingPath("$.page.size")
                .isEqualTo(pageSize);

        assertThat(secondPage).bodyJson()
                .extractingPath("$.page.totalElements")
                .isEqualTo(pageSize + 1);

        assertThat(secondPage).bodyJson()
                .extractingPath("$.page.totalPages")
                .isEqualTo(2);

        MvcTestResult beyondLastPage = mockMvc.get()
                .uri("/comments/memory/{memoryID}?page=2", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(beyondLastPage).hasStatus(HttpStatus.OK);

        assertThat(beyondLastPage).bodyJson()
                .extractingPath("$.content")
                .asArray()
                .isEmpty();

        assertThat(beyondLastPage).bodyJson()
                .extractingPath("$.page.number")
                .isEqualTo(2);

        assertThat(beyondLastPage).bodyJson()
                .extractingPath("$.page.totalElements")
                .isEqualTo(pageSize + 1);

        assertThat(beyondLastPage).bodyJson()
                .extractingPath("$.page.totalPages")
                .isEqualTo(2);
    }

    @Test
    void shouldAllowOwnerToListCommentsFromPrivateMemory()
            throws Exception {
        AuthenticatedUser owner =
                createUser(PrivacyTypes.PRIVATE);

        UUID memoryID = publishMemory(
                owner, PrivacyTypes.PRIVATE
        );

        UUID commentID = publishComment(
                owner, memoryID, TEXT
        );

        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + owner.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(commentID.toString());
    }

    @Test
    void shouldRejectListingCommentsFromPrivateMemoryEvenAsFollower()
            throws Exception {
        AuthenticatedUser owner =
                createUser(PrivacyTypes.PUBLIC);

        AuthenticatedUser viewer =
                createUser(PrivacyTypes.PUBLIC);

        followUser(viewer, owner);

        UUID memoryID = publishMemory(
                owner, PrivacyTypes.PRIVATE
        );

        publishComment(owner, memoryID, TEXT);

        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldAllowListingPrivateAccountsCommentsOnlyAfterFollowApproval()
            throws Exception {
        AuthenticatedUser owner =
                createUser(PrivacyTypes.PRIVATE);

        AuthenticatedUser viewer =
                createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                owner, PrivacyTypes.PUBLIC
        );

        UUID commentID = publishComment(
                owner, memoryID, TEXT
        );

        MvcTestResult beforeFollowing = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(beforeFollowing)
                .hasStatus(HttpStatus.NOT_FOUND);

        followUser(viewer, owner);

        MvcTestResult pendingRequest = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(pendingRequest)
                .hasStatus(HttpStatus.NOT_FOUND);

        acceptFollowRequest(owner, viewer);

        MvcTestResult approvedFollower = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(approvedFollower).hasStatus(HttpStatus.OK);

        assertThat(approvedFollower).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(commentID.toString());
    }

    @Test
    void shouldRejectListingCommentsFromNonexistentMemory()
            throws Exception {
        AuthenticatedUser user =
                createUser(PrivacyTypes.PUBLIC);

        MvcTestResult result = mockMvc.get()
                .uri(
                        "/comments/memory/{memoryID}",
                        UUID.randomUUID()
                )
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRejectUnauthenticatedCommentListing()
            throws Exception {
        AuthenticatedUser user =
                createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(
                user, PrivacyTypes.PUBLIC
        );

        publishComment(user, memoryID, TEXT);

        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldUpdateAndPersistComment() throws Exception {
        AuthenticatedUser owner = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(owner, PrivacyTypes.PUBLIC);

        UUID commentID = publishComment(author, memoryID, TEXT);

        var createdAt = repository.findById(commentID)
                .orElseThrow()
                .getCreatedAt();

        UpdateCommentDTO dto = new UpdateCommentDTO(UPDATED_TEXT);

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.text")
                .isEqualTo(UPDATED_TEXT);

        flushAndClear();

        Comment comment = repository.findById(commentID)
                .orElseThrow();

        assertThat(comment.getText()).isEqualTo(UPDATED_TEXT);
        assertThat(comment.getCreatedAt()).isEqualTo(createdAt);

        assertThat(comment.getUser().getUuid())
                .isEqualTo(author.uuid());

        assertThat(comment.getMemory().getUuid())
                .isEqualTo(memoryID);
    }

    @Test
    void shouldRejectUpdatingCommentWithInvalidText() throws Exception {
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(author, PrivacyTypes.PUBLIC);

        UUID commentID = publishComment(author, memoryID, TEXT);

        UpdateCommentDTO dto = new UpdateCommentDTO("");

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        flushAndClear();

        assertThat(repository.findById(commentID)
                .orElseThrow()
                .getText())
                .isEqualTo(TEXT);
    }

    @Test
    void shouldRejectMemoryOwnerEditingAnotherUsersComment()
            throws Exception {

        AuthenticatedUser owner = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(owner, PrivacyTypes.PUBLIC);

        UUID commentID = publishComment(author, memoryID, TEXT);

        UpdateCommentDTO dto = new UpdateCommentDTO(UPDATED_TEXT);

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + owner.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        flushAndClear();

        assertThat(repository.findById(commentID)
                .orElseThrow()
                .getText())
                .isEqualTo(TEXT);
    }

    @Test
    void shouldRejectUpdatingNonexistentComment() throws Exception {
        AuthenticatedUser user = createUser(PrivacyTypes.PUBLIC);

        UpdateCommentDTO dto = new UpdateCommentDTO(UPDATED_TEXT);

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRejectUnauthenticatedCommentUpdate() throws Exception {
        UpdateCommentDTO dto = new UpdateCommentDTO(UPDATED_TEXT);

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldRejectCommentUpdateAndDeletionAfterLosingMemoryAccess()
            throws Exception {

        AuthenticatedUser owner = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(owner, PrivacyTypes.PUBLIC);

        UUID commentID = publishComment(author, memoryID, TEXT);

        MvcTestResult memoryUpdate = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("visibility", "PRIVATE")
                .header("Authorization", "Bearer " + owner.token())
                .exchange();

        assertThat(memoryUpdate).hasStatus(HttpStatus.OK);

        flushAndClear();

        UpdateCommentDTO dto = new UpdateCommentDTO(UPDATED_TEXT);

        MvcTestResult updateResult = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(updateResult).hasStatus(HttpStatus.NOT_FOUND);

        MvcTestResult deleteResult = mockMvc.delete()
                .uri("/comments/delete/{commentID}", commentID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(deleteResult).hasStatus(HttpStatus.NOT_FOUND);

        flushAndClear();

        assertThat(repository.findById(commentID)
                .orElseThrow()
                .getText())
                .isEqualTo(TEXT);
    }

    @Test
    void shouldDeleteOwnCommentAndUpdateCommentsCount()
            throws Exception {

        AuthenticatedUser owner = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(owner, PrivacyTypes.PUBLIC);

        UUID commentID = publishComment(author, memoryID, TEXT);

        UUID remainingCommentID = publishComment(
                owner, memoryID, UPDATED_TEXT
        );

        MvcTestResult beforeDeletion = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(beforeDeletion).hasStatus(HttpStatus.OK);

        assertThat(beforeDeletion).bodyJson()
                .extractingPath("$.commentsCount")
                .isEqualTo(2);

        MvcTestResult result = mockMvc.delete()
                .uri("/comments/delete/{commentID}", commentID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();

        assertThat(repository.findById(commentID)).isEmpty();

        assertThat(repository.findById(remainingCommentID))
                .isPresent();

        assertThat(memoryRepository.existsById(memoryID)).isTrue();

        MvcTestResult memoryResult = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(memoryResult).hasStatus(HttpStatus.OK);

        assertThat(memoryResult).bodyJson()
                .extractingPath("$.commentsCount")
                .isEqualTo(1);

        MvcTestResult commentsResult = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + author.token())
                .exchange();

        assertThat(commentsResult).hasStatus(HttpStatus.OK);

        assertThat(commentsResult).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(remainingCommentID.toString());
    }

    @Test
    void shouldRejectMemoryOwnerDeletingAnotherUsersComment()
            throws Exception {

        AuthenticatedUser owner = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(owner, PrivacyTypes.PUBLIC);

        UUID commentID = publishComment(author, memoryID, TEXT);

        MvcTestResult result = mockMvc.delete()
                .uri("/comments/delete/{commentID}", commentID)
                .header("Authorization", "Bearer " + owner.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();

        assertThat(repository.findById(commentID)).isEmpty();

        assertThat(memoryRepository.existsById(memoryID)).isTrue();
    }

    @Test
    void shouldRejectDeletingCommentWithoutOwnership()
            throws Exception {

        AuthenticatedUser owner = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser anotherUser = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(owner, PrivacyTypes.PUBLIC);

        UUID commentID = publishComment(author, memoryID, TEXT);

        MvcTestResult result = mockMvc.delete()
                .uri("/comments/delete/{commentID}", commentID)
                .header("Authorization", "Bearer " + anotherUser.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        flushAndClear();

        assertThat(repository.findById(commentID)).isPresent();
    }

    @Test
    void shouldRejectDeletingNonexistentComment() throws Exception {
        AuthenticatedUser user = createUser(PrivacyTypes.PUBLIC);

        MvcTestResult result = mockMvc.delete()
                .uri("/comments/delete/{commentID}", UUID.randomUUID())
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRejectUnauthenticatedCommentDeletion()
            throws Exception {

        AuthenticatedUser author = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(author, PrivacyTypes.PUBLIC);

        UUID commentID = publishComment(author, memoryID, TEXT);

        MvcTestResult result = mockMvc.delete()
                .uri("/comments/delete/{commentID}", commentID)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(repository.existsById(commentID)).isTrue();
    }

    @Test
    void shouldDeleteAssociatedCommentsWhenMemoryIsDeleted()
            throws Exception {

        AuthenticatedUser owner = createUser(PrivacyTypes.PUBLIC);
        AuthenticatedUser viewer = createUser(PrivacyTypes.PUBLIC);

        UUID memoryID = publishMemory(owner, PrivacyTypes.PUBLIC);

        UUID anotherMemoryID = publishMemory(owner, PrivacyTypes.PUBLIC);

        UUID firstCommentID = publishComment(owner, memoryID, TEXT);

        UUID secondCommentID = publishComment(viewer, memoryID, UPDATED_TEXT);

        UUID unrelatedCommentID = publishComment(
                viewer, anotherMemoryID, TEXT
        );

        MvcTestResult result = mockMvc.delete()
                .uri("/memories/me/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + owner.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();

        assertThat(memoryRepository.existsById(memoryID)).isFalse();

        assertThat(repository.existsById(firstCommentID)).isFalse();
        assertThat(repository.existsById(secondCommentID)).isFalse();

        assertThat(repository.existsById(unrelatedCommentID)).isTrue();

        assertThat(memoryRepository.existsById(anotherMemoryID))
                .isTrue();
    }
}
