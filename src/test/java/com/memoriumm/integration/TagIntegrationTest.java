package com.memoriumm.integration;

import com.memoriumm.dtos.CreateUserDTO;
import com.memoriumm.dtos.LoginRequestDTO;
import com.memoriumm.dtos.CreateTagDTO;
import com.memoriumm.dtos.UpdateTagDTO;
import com.memoriumm.entities.Memory;
import com.memoriumm.entities.Tag;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.enums.TagType;
import com.memoriumm.repositories.TagRepository;
import com.memoriumm.repositories.UserRepository;
import com.memoriumm.repositories.MemoryRepository;
import com.memoriumm.services.EmailService;
import com.memoriumm.services.QueryCacheService;
import com.memoriumm.services.S3Service;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "app.frontend-url=http://localhost:5173")
@AutoConfigureMockMvc
@Testcontainers
@Execution(ExecutionMode.SAME_THREAD)
@Transactional
class TagIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16");

    private static final String REDIS_PASSWORD = "memoriumm-test-password";

    @Container
    static final GenericContainer<?> redis =
            new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
                    .withExposedPorts(6379)
                    .withCommand(
                            "redis-server",
                            "--requirepass", REDIS_PASSWORD,
                            "--save", "",
                            "--appendonly", "no"
                    )
                    .waitingFor(Wait.forLogMessage(
                            ".*Ready to accept connections.*\\n", 1
                    ));

    @DynamicPropertySource
    static void configureRedis(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> REDIS_PASSWORD);
        registry.add("spring.data.redis.database", () -> 0);
        registry.add("spring.data.redis.ssl.enabled", () -> false);
        registry.add("spring.data.redis.connect-timeout", () -> "2s");
        registry.add("spring.data.redis.timeout", () -> "2s");
        registry.add("spring.data.redis.url", () ->
                "redis://:" + REDIS_PASSWORD + "@" + redis.getHost()
                        + ":" + redis.getMappedPort(6379) + "/0");
    }

    @Autowired
    private MockMvcTester mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TagRepository repository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MemoryRepository memoryRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private QueryCacheService queryCacheService;

    @MockitoBean
    private S3Service s3Service;

    @MockitoBean
    private EmailService emailService;

    private static final String NAME = "Outono";
    private static final String ICON = "leaf";
    private static final String PASSWORD = "Password123#";

    @BeforeEach
    void clearRedisBeforeEachTest() throws Exception {
        var result = redis.execInContainer(
                "redis-cli", "--no-auth-warning",
                "-a", REDIS_PASSWORD, "FLUSHDB"
        );

        assertThat(result.getExitCode())
                .withFailMessage(result.getStderr())
                .isZero();
        assertThat(result.getStdout().trim()).isEqualTo("OK");
    }

    private record AuthenticatedUser(
            UUID uuid,
            String username,
            String token
    ) {}

    private AuthenticatedUser createUser() throws Exception {
        String username = "user" + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 16);

        CreateUserDTO dto = new CreateUserDTO(
                "Maria Silva",
                username + "@example.com",
                username,
                PASSWORD,
                PrivacyTypes.PUBLIC
        );

        MvcTestResult signupResult = mockMvc.post()
                .uri("/users/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(signupResult)
                .hasStatus(HttpStatus.CREATED);

        // Fixture de conta verificada: estes testes são de tags,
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

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private Integer registerTag(
            AuthenticatedUser user,
            String name,
            String icon,
            TagType visibility
    ) throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                name, icon, visibility
        );

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        Integer tagID = objectMapper.readTree(
                result.getResponse().getContentAsString()
        ).get("id").asInt();

        flushAndClear();

        return tagID;
    }

    private Integer createDefaultTag(String name) {
        Tag tag = new Tag();

        tag.setName(name);
        tag.setIcon(ICON);
        tag.setVisibility(TagType.DEFAULT);

        Tag savedTag = repository.saveAndFlush(tag);

        Integer tagID = savedTag.getId();

        flushAndClear();

        return tagID;
    }

    @Test
    void contextLoads() {
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldRegisterAndPersistTag(
            TagType visibility
    ) throws Exception {
        AuthenticatedUser user = createUser();

        CreateTagDTO dto = new CreateTagDTO(
                NAME, ICON, visibility
        );

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        assertThat(result).bodyJson()
                .extractingPath("$.name")
                .isEqualTo(NAME);

        assertThat(result).bodyJson()
                .extractingPath("$.icon")
                .isEqualTo(ICON);

        assertThat(result).bodyJson()
                .extractingPath("$.visibility")
                .isEqualTo(visibility.name());

        Integer tagID = objectMapper.readTree(
                result.getResponse().getContentAsString()
        ).get("id").asInt();

        flushAndClear();

        Tag persistedTag = repository.findById(tagID)
                .orElseThrow();

        assertThat(persistedTag.getName()).isEqualTo(NAME);
        assertThat(persistedTag.getIcon()).isEqualTo(ICON);
        assertThat(persistedTag.getVisibility()).isEqualTo(visibility);

        assertThat(persistedTag.getCreatedBy().getUuid())
                .isEqualTo(user.uuid());
    }

    @Test
    void shouldRegisterAndPersistTagWithoutIcon() throws Exception {
        AuthenticatedUser user = createUser();

        Integer tagID = registerTag(
                user, NAME, null, TagType.PRIVATE
        );

        Tag persistedTag = repository.findById(tagID)
                .orElseThrow();

        assertThat(persistedTag.getIcon()).isNull();

        assertThat(persistedTag.getCreatedBy().getUuid())
                .isEqualTo(user.uuid());
    }

    @Test
    void shouldRejectDuplicateTagNameForSameUser() throws Exception {
        AuthenticatedUser user = createUser();

        Integer originalTagID = registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        CreateTagDTO dto = new CreateTagDTO(
                NAME, "heart", TagType.COMMUNITY
        );

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CONFLICT);

        flushAndClear();

        List<Tag> tags = repository.findAllByCreatedBy_UuidOrderByIdAsc(
                user.uuid(), Pageable.unpaged()
        ).getContent();

        assertThat(tags)
                .extracting(Tag::getId)
                .containsExactly(originalTagID);

        Tag originalTag = repository.findById(originalTagID)
                .orElseThrow();

        assertThat(originalTag.getIcon()).isEqualTo(ICON);

        assertThat(originalTag.getVisibility())
                .isEqualTo(TagType.PRIVATE);
    }

    @Test
    void shouldAllowDifferentUsersToRegisterSameTagName() throws Exception {
        AuthenticatedUser firstUser = createUser();
        AuthenticatedUser secondUser = createUser();

        Integer firstTagID = registerTag(
                firstUser, NAME, ICON, TagType.PRIVATE
        );

        Integer secondTagID = registerTag(
                secondUser, NAME, "heart", TagType.COMMUNITY
        );

        assertThat(firstTagID).isNotEqualTo(secondTagID);

        Tag firstTag = repository.findById(firstTagID)
                .orElseThrow();

        Tag secondTag = repository.findById(secondTagID)
                .orElseThrow();

        assertThat(firstTag.getName()).isEqualTo(NAME);
        assertThat(secondTag.getName()).isEqualTo(NAME);

        assertThat(firstTag.getCreatedBy().getUuid())
                .isEqualTo(firstUser.uuid());

        assertThat(secondTag.getCreatedBy().getUuid())
                .isEqualTo(secondUser.uuid());
    }

    @Test
    void shouldRejectDefaultTagRegistration() throws Exception {
        AuthenticatedUser user = createUser();

        CreateTagDTO dto = new CreateTagDTO(
                NAME, ICON, TagType.DEFAULT
        );

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        flushAndClear();

        assertThat(repository.findAllByCreatedBy_UuidOrderByIdAsc(
                user.uuid(), Pageable.unpaged()
        ).getContent()).isEmpty();
    }

    @Test
    void shouldRejectUnauthenticatedTagRegistration() throws Exception {
        long initialCount = repository.count();

        CreateTagDTO dto = new CreateTagDTO(
                NAME, ICON, TagType.PRIVATE
        );

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(repository.count()).isEqualTo(initialCount);
    }

    @Test
    void shouldUpdateAndPersistTag() throws Exception {
        AuthenticatedUser user = createUser();

        Integer tagID = registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", "snowflake", TagType.COMMUNITY
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", tagID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.name")
                .isEqualTo("Inverno");

        assertThat(result).bodyJson()
                .extractingPath("$.icon")
                .isEqualTo("snowflake");

        assertThat(result).bodyJson()
                .extractingPath("$.visibility")
                .isEqualTo("COMMUNITY");

        flushAndClear();

        Tag persistedTag = repository.findById(tagID)
                .orElseThrow();

        assertThat(persistedTag.getName()).isEqualTo("Inverno");
        assertThat(persistedTag.getIcon()).isEqualTo("snowflake");

        assertThat(persistedTag.getVisibility())
                .isEqualTo(TagType.COMMUNITY);

        assertThat(persistedTag.getCreatedBy().getUuid())
                .isEqualTo(user.uuid());
    }

    @Test
    void shouldPartiallyUpdateTagWithoutChangingOtherFields() throws Exception {
        AuthenticatedUser user = createUser();

        Integer tagID = registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", tagID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "name": "Inverno"
                    }
                    """)
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        flushAndClear();

        Tag persistedTag = repository.findById(tagID)
                .orElseThrow();

        assertThat(persistedTag.getName()).isEqualTo("Inverno");
        assertThat(persistedTag.getIcon()).isEqualTo(ICON);

        assertThat(persistedTag.getVisibility())
                .isEqualTo(TagType.PRIVATE);
    }

    @Test
    void shouldRejectUpdatingTagToExistingName() throws Exception {
        AuthenticatedUser user = createUser();

        Integer tagID = registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        registerTag(
                user, "Inverno", "snowflake", TagType.COMMUNITY
        );

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", tagID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CONFLICT);

        flushAndClear();

        Tag persistedTag = repository.findById(tagID)
                .orElseThrow();

        assertThat(persistedTag.getName()).isEqualTo(NAME);

        assertThat(repository.findAllByCreatedBy_UuidOrderByIdAsc(
                user.uuid(), Pageable.unpaged()
        ).getContent())
                .hasSize(2);
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldRejectUpdatingAnotherUsersTag(
            TagType visibility
    ) throws Exception {
        AuthenticatedUser owner = createUser();
        AuthenticatedUser anotherUser = createUser();

        Integer tagID = registerTag(
                owner, NAME, ICON, visibility
        );

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", "snowflake", null
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", tagID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + anotherUser.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        flushAndClear();

        Tag persistedTag = repository.findById(tagID)
                .orElseThrow();

        assertThat(persistedTag.getName()).isEqualTo(NAME);
        assertThat(persistedTag.getIcon()).isEqualTo(ICON);
        assertThat(persistedTag.getVisibility()).isEqualTo(visibility);

        assertThat(persistedTag.getCreatedBy().getUuid())
                .isEqualTo(owner.uuid());
    }

    @Test
    void shouldRejectUpdatingDefaultTag() throws Exception {
        AuthenticatedUser user = createUser();

        Integer tagID = createDefaultTag("Default Test");

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", tagID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        flushAndClear();

        Tag persistedTag = repository.findById(tagID)
                .orElseThrow();

        assertThat(persistedTag.getName()).isEqualTo("Default Test");

        assertThat(persistedTag.getVisibility())
                .isEqualTo(TagType.DEFAULT);

        assertThat(persistedTag.getCreatedBy()).isNull();
    }

    @Test
    void shouldRejectChangingTagVisibilityToDefault() throws Exception {
        AuthenticatedUser user = createUser();

        Integer tagID = registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        UpdateTagDTO dto = new UpdateTagDTO(
                null, null, TagType.DEFAULT
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", tagID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        flushAndClear();

        Tag persistedTag = repository.findById(tagID)
                .orElseThrow();

        assertThat(persistedTag.getVisibility())
                .isEqualTo(TagType.PRIVATE);
    }

    @Test
    void shouldRejectUpdatingNonexistentTag() throws Exception {
        AuthenticatedUser user = createUser();

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", Integer.MAX_VALUE)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldReturnOnlyAuthenticatedUsersTags() throws Exception {
        AuthenticatedUser user = createUser();
        AuthenticatedUser anotherUser = createUser();

        Integer privateTagID = registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        Integer communityTagID = registerTag(
                user, "Inverno", "snowflake", TagType.COMMUNITY
        );

        registerTag(
                anotherUser, "Verão", "sun", TagType.PRIVATE
        );

        registerTag(
                anotherUser, "Primavera", "flower", TagType.COMMUNITY
        );

        createDefaultTag("Default Test");

        MvcTestResult result = mockMvc.get()
                .uri("/tags/user/all")
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].id")
                .asArray()
                .containsExactlyInAnyOrder(
                        privateTagID, communityTagID
                );

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].visibility")
                .asArray()
                .containsExactlyInAnyOrder("PRIVATE", "COMMUNITY");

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
    void shouldReturnEmptyPageWhenAuthenticatedUserHasNoTags()
            throws Exception {
        AuthenticatedUser user = createUser();
        AuthenticatedUser anotherUser = createUser();

        registerTag(
                anotherUser, NAME, ICON, TagType.PRIVATE
        );

        MvcTestResult result = mockMvc.get()
                .uri("/tags/user/all")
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
    void shouldRejectUnauthenticatedUserTagsAccess() {
        MvcTestResult result = mockMvc.get()
                .uri("/tags/user/all")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturnCommunityTagsFromDifferentUsers() throws Exception {
        AuthenticatedUser user = createUser();
        AuthenticatedUser anotherUser = createUser();

        Integer firstTagID = registerTag(
                user, NAME, ICON, TagType.COMMUNITY
        );

        Integer secondTagID = registerTag(
                anotherUser, "Inverno", "snowflake", TagType.COMMUNITY
        );

        registerTag(
                user, "Verão", "sun", TagType.PRIVATE
        );

        registerTag(
                anotherUser, "Primavera", "flower", TagType.PRIVATE
        );

        createDefaultTag("Default Test");

        MvcTestResult result = mockMvc.get()
                .uri("/tags/all")
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].id")
                .asArray()
                .containsExactlyInAnyOrder(
                        firstTagID, secondTagID
                );

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].visibility")
                .asArray()
                .containsExactly("COMMUNITY", "COMMUNITY");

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
    void shouldReturnEmptyPageWhenNoCommunityTagsExist()
            throws Exception {
        AuthenticatedUser user = createUser();

        registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        createDefaultTag("Default Test");

        MvcTestResult result = mockMvc.get()
                .uri("/tags/all")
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
    void shouldRejectUnauthenticatedCommunityTagsAccess() {
        MvcTestResult result = mockMvc.get()
                .uri("/tags/all")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private int readTagPageSize(
            AuthenticatedUser viewer,
            String endpoint
    ) throws Exception {
        MvcTestResult result = mockMvc.get()
                .uri(endpoint)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        int pageSize = objectMapper.readTree(
                result.getResponse().getContentAsString()
        ).path("page").path("size").asInt();

        assertThat(pageSize).isBetween(1, 50);
        return pageSize;
    }

    private Integer persistTag(
            User creator,
            String name,
            TagType visibility
    ) {
        Tag tag = new Tag();
        tag.setCreatedBy(creator);
        tag.setName(name);
        tag.setIcon(ICON);
        tag.setVisibility(visibility);

        return repository.saveAndFlush(tag).getId();
    }

    private void assertTagPage(
            AuthenticatedUser viewer,
            String endpoint,
            int pageNumber,
            int pageSize,
            int totalElements,
            List<Integer> expectedIds
    ) {
        MvcTestResult result = mockMvc.get()
                .uri(endpoint + "?page=" + pageNumber)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].id")
                .asArray()
                .containsExactlyElementsOf(expectedIds);

        assertThat(result).bodyJson()
                .extractingPath("$.page.number")
                .isEqualTo(pageNumber);

        assertThat(result).bodyJson()
                .extractingPath("$.page.size")
                .isEqualTo(pageSize);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalElements")
                .isEqualTo(totalElements);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalPages")
                .isEqualTo((totalElements + pageSize - 1) / pageSize);
    }

    @Test
    void shouldPaginateAuthenticatedUsersTagsInIdOrder()
            throws Exception {
        AuthenticatedUser user = createUser();
        AuthenticatedUser anotherUser = createUser();

        int pageSize = readTagPageSize(user, "/tags/user/all");

        User creator = userRepository.findById(user.uuid())
                .orElseThrow();

        User anotherCreator = userRepository.findById(anotherUser.uuid())
                .orElseThrow();

        List<Integer> expectedIds = new ArrayList<>();

        for (int i = 0; i <= pageSize; i++) {
            TagType visibility = i % 2 == 0
                    ? TagType.PRIVATE
                    : TagType.COMMUNITY;

            expectedIds.add(persistTag(
                    creator, "Tag pessoal " + i, visibility
            ));
        }

        persistTag(anotherCreator, "Tag de outro usuário", TagType.PRIVATE);
        persistTag(anotherCreator, "Tag comunitária alheia", TagType.COMMUNITY);
        createDefaultTag("Default Pagination Personal");

        expectedIds.sort(Integer::compareTo);
        flushAndClear();

        assertTagPage(user, "/tags/user/all", 0, pageSize, pageSize + 1,
                expectedIds.subList(0, pageSize));

        assertTagPage(user, "/tags/user/all", 1, pageSize, pageSize + 1,
                expectedIds.subList(pageSize, pageSize + 1));

        assertTagPage(user, "/tags/user/all", 2, pageSize, pageSize + 1,
                List.of());
    }

    @Test
    void shouldPaginateOnlyCommunityTagsFromAllUsersInIdOrder()
            throws Exception {
        AuthenticatedUser user = createUser();
        AuthenticatedUser anotherUser = createUser();

        int pageSize = readTagPageSize(user, "/tags/all");

        User creator = userRepository.findById(user.uuid())
                .orElseThrow();

        User anotherCreator = userRepository.findById(anotherUser.uuid())
                .orElseThrow();

        List<Integer> expectedIds = new ArrayList<>();

        for (int i = 0; i <= pageSize; i++) {
            User owner = i % 2 == 0 ? creator : anotherCreator;

            expectedIds.add(persistTag(
                    owner, "Tag comunitária " + i, TagType.COMMUNITY
            ));
        }

        persistTag(creator, "Tag privada", TagType.PRIVATE);
        persistTag(anotherCreator, "Outra tag privada", TagType.PRIVATE);
        createDefaultTag("Default Pagination Community");

        expectedIds.sort(Integer::compareTo);
        flushAndClear();

        queryCacheService.invalidate("community-tags:version");

        assertTagPage(user, "/tags/all", 0, pageSize, pageSize + 1,
                expectedIds.subList(0, pageSize));

        assertTagPage(user, "/tags/all", 1, pageSize, pageSize + 1,
                expectedIds.subList(pageSize, pageSize + 1));

        assertTagPage(user, "/tags/all", 2, pageSize, pageSize + 1,
                List.of());
    }

    @Test
    void shouldReturnOnlyDefaultTags() throws Exception {
        AuthenticatedUser user = createUser();

        Integer firstTagID = createDefaultTag("Default Test One");
        Integer secondTagID = createDefaultTag("Default Test Two");

        Integer privateTagID = registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        Integer communityTagID = registerTag(
                user, "Inverno", "snowflake", TagType.COMMUNITY
        );

        MvcTestResult result = mockMvc.get()
                .uri("/tags/all/default")
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$[*].id")
                .asArray()
                .contains(firstTagID, secondTagID)
                .doesNotContain(privateTagID, communityTagID);

        assertThat(result).bodyJson()
                .extractingPath("$[*].visibility")
                .asArray()
                .allMatch("DEFAULT"::equals);
    }

    @Test
    void shouldRejectUnauthenticatedDefaultTagsAccess() {
        MvcTestResult result = mockMvc.get()
                .uri("/tags/all/default")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldDeletePersistedTag(
            TagType visibility
    ) throws Exception {
        AuthenticatedUser user = createUser();

        Integer tagID = registerTag(
                user, NAME, ICON, visibility
        );

        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", tagID)
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();

        assertThat(repository.findById(tagID)).isEmpty();

        assertThat(repository.findAllByCreatedBy_UuidOrderByIdAsc(
                user.uuid(), Pageable.unpaged()
        ).getContent()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldRejectDeletingAnotherUsersTag(
            TagType visibility
    ) throws Exception {
        AuthenticatedUser owner = createUser();
        AuthenticatedUser anotherUser = createUser();

        Integer tagID = registerTag(
                owner, NAME, ICON, visibility
        );

        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", tagID)
                .header("Authorization", "Bearer " + anotherUser.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        flushAndClear();

        Tag persistedTag = repository.findById(tagID)
                .orElseThrow();

        assertThat(persistedTag.getCreatedBy().getUuid())
                .isEqualTo(owner.uuid());

        assertThat(persistedTag.getName()).isEqualTo(NAME);
        assertThat(persistedTag.getVisibility()).isEqualTo(visibility);
    }

    @Test
    void shouldRejectDeletingDefaultTag() throws Exception {
        AuthenticatedUser user = createUser();

        Integer tagID = createDefaultTag("Default Test");

        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", tagID)
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        flushAndClear();

        assertThat(repository.findById(tagID)).isPresent();
    }

    @Test
    void shouldRejectDeletingNonexistentTag() throws Exception {
        AuthenticatedUser user = createUser();

        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", Integer.MAX_VALUE)
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRejectUnauthenticatedTagDeletion() throws Exception {
        AuthenticatedUser user = createUser();

        Integer tagID = registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", tagID)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        flushAndClear();

        assertThat(repository.findById(tagID)).isPresent();
    }

    @Test
    void shouldAllowRegisteringSameNameAfterTagDeletion()
            throws Exception {
        AuthenticatedUser user = createUser();

        Integer originalTagID = registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", originalTagID)
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();

        Integer newTagID = registerTag(
                user, NAME, ICON, TagType.COMMUNITY
        );

        assertThat(newTagID).isNotEqualTo(originalTagID);

        assertThat(repository.findById(originalTagID)).isEmpty();

        assertThat(repository.findById(newTagID)).isPresent();
    }

    private MvcTestResult publishMemoryWithTags(
            AuthenticatedUser user,
            Integer... tagIDs
    ) {
        when(s3Service.uploadMemoryPicture(
                any(MultipartFile.class)
        )).thenReturn("memories/test-photo.jpg");

        when(s3Service.generatePresignedUrl(
                "memories/test-photo.jpg"
        )).thenReturn("https://example.com/photo.jpg");

        MockMultipartFile photo = new MockMultipartFile(
                "photo",
                "memory.jpg",
                MediaType.IMAGE_JPEG_VALUE,
                new byte[]{1, 2, 3}
        );

        String[] ids = Arrays.stream(tagIDs)
                .map(String::valueOf)
                .toArray(String[]::new);

        return mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", "Uma memória de outono")
                .param("description", "Um dia especial.")
                .param("visibility", "PUBLIC")
                .param("tagIds", ids)
                .header("Authorization", "Bearer " + user.token())
                .exchange();
    }

    private UUID extractMemoryID(
            MvcTestResult result
    ) throws Exception {
        return UUID.fromString(
                objectMapper.readTree(
                        result.getResponse().getContentAsString()
                ).get("uuid").asText()
        );
    }

    @Test
    void shouldPublishMemoryWithAllowedTags() throws Exception {
        AuthenticatedUser user = createUser();
        AuthenticatedUser anotherUser = createUser();

        Integer privateTagID = registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        Integer communityTagID = registerTag(
                anotherUser, "Inverno", "snowflake", TagType.COMMUNITY
        );

        Integer defaultTagID = createDefaultTag("Default Test");

        MvcTestResult result = publishMemoryWithTags(
                user, privateTagID, communityTagID, defaultTagID
        );

        assertThat(result).hasStatus(HttpStatus.CREATED);

        assertThat(result).bodyJson()
                .extractingPath("$.tags[*].id")
                .asArray()
                .containsExactlyInAnyOrder(
                        privateTagID,
                        communityTagID,
                        defaultTagID
                );

        UUID memoryID = extractMemoryID(result);

        flushAndClear();

        Memory memory = memoryRepository.findById(memoryID)
                .orElseThrow();

        assertThat(memory.getTags())
                .extracting(Tag::getId)
                .containsExactlyInAnyOrder(
                        privateTagID,
                        communityTagID,
                        defaultTagID
                );
    }

    @Test
    void shouldRejectPublishingMemoryWithAnotherUsersPrivateTag()
            throws Exception {
        AuthenticatedUser user = createUser();
        AuthenticatedUser anotherUser = createUser();

        Integer privateTagID = registerTag(
                anotherUser, NAME, ICON, TagType.PRIVATE
        );

        long initialCount = memoryRepository.count();

        MvcTestResult result = publishMemoryWithTags(
                user, privateTagID
        );

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        flushAndClear();

        assertThat(memoryRepository.count())
                .isEqualTo(initialCount);
    }

    @Test
    void shouldRejectPublishingMemoryWithNonexistentTag()
            throws Exception {
        AuthenticatedUser user = createUser();

        long initialCount = memoryRepository.count();

        MvcTestResult result = publishMemoryWithTags(
                user, Integer.MAX_VALUE
        );

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        flushAndClear();

        assertThat(memoryRepository.count())
                .isEqualTo(initialCount);
    }

    @Test
    void shouldHidePrivateTagFromOtherMemoryViewers()
            throws Exception {
        AuthenticatedUser owner = createUser();
        AuthenticatedUser viewer = createUser();

        Integer privateTagID = registerTag(
                owner, NAME, ICON, TagType.PRIVATE
        );

        Integer communityTagID = registerTag(
                owner, "Inverno", "snowflake", TagType.COMMUNITY
        );

        MvcTestResult publishResult = publishMemoryWithTags(
                owner, privateTagID, communityTagID
        );

        assertThat(publishResult).hasStatus(HttpStatus.CREATED);

        UUID memoryID = extractMemoryID(publishResult);

        flushAndClear();

        MvcTestResult ownerResult = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + owner.token())
                .exchange();

        assertThat(ownerResult).hasStatus(HttpStatus.OK);

        assertThat(ownerResult).bodyJson()
                .extractingPath("$.tags[*].id")
                .asArray()
                .containsExactlyInAnyOrder(
                        privateTagID, communityTagID
                );

        MvcTestResult viewerResult = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .header("Authorization", "Bearer " + viewer.token())
                .exchange();

        assertThat(viewerResult).hasStatus(HttpStatus.OK);

        assertThat(viewerResult).bodyJson()
                .extractingPath("$.tags[*].id")
                .asArray()
                .containsExactly(communityTagID);
    }

    @Test
    void shouldDeleteAssociatedTagWithoutDeletingMemory()
            throws Exception {
        AuthenticatedUser user = createUser();

        Integer privateTagID = registerTag(
                user, NAME, ICON, TagType.PRIVATE
        );

        Integer communityTagID = registerTag(
                user, "Inverno", "snowflake", TagType.COMMUNITY
        );

        MvcTestResult publishResult = publishMemoryWithTags(
                user, privateTagID, communityTagID
        );

        assertThat(publishResult).hasStatus(HttpStatus.CREATED);

        UUID memoryID = extractMemoryID(publishResult);

        flushAndClear();

        MvcTestResult deleteResult = mockMvc.delete()
                .uri("/tags/delete/{tagID}", privateTagID)
                .header("Authorization", "Bearer " + user.token())
                .exchange();

        assertThat(deleteResult).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();

        assertThat(repository.findById(privateTagID)).isEmpty();

        Memory persistedMemory = memoryRepository.findById(memoryID)
                .orElseThrow();

        assertThat(persistedMemory.getTags())
                .extracting(Tag::getId)
                .containsExactly(communityTagID);

        assertThat(persistedMemory.getTitle())
                .isEqualTo("Uma memória de outono");
    }

    @Test
    void shouldDeleteCommunityTagUsedByAnotherUsersMemory()
            throws Exception {
        AuthenticatedUser tagOwner = createUser();
        AuthenticatedUser memoryOwner = createUser();

        Integer tagID = registerTag(
                tagOwner, NAME, ICON, TagType.COMMUNITY
        );

        MvcTestResult publishResult = publishMemoryWithTags(
                memoryOwner, tagID
        );

        assertThat(publishResult).hasStatus(HttpStatus.CREATED);

        UUID memoryID = extractMemoryID(publishResult);

        flushAndClear();

        MvcTestResult deleteResult = mockMvc.delete()
                .uri("/tags/delete/{tagID}", tagID)
                .header("Authorization", "Bearer " + tagOwner.token())
                .exchange();

        assertThat(deleteResult).hasStatus(HttpStatus.NO_CONTENT);

        flushAndClear();

        assertThat(repository.findById(tagID)).isEmpty();

        Memory persistedMemory = memoryRepository.findById(memoryID)
                .orElseThrow();

        assertThat(persistedMemory.getTags()).isEmpty();

        assertThat(persistedMemory.getUser().getUuid())
                .isEqualTo(memoryOwner.uuid());
    }
}
