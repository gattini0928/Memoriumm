package com.memoriumm.controllers;

import com.memoriumm.dtos.MemoryResponseDTO;
import com.memoriumm.dtos.UpdateMemoryDTO;
import com.memoriumm.dtos.UserMemoryResponse;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.exception.*;
import com.memoriumm.services.MemoryService;
import com.memoriumm.config.SecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.multipart.MultipartFile;
import com.memoriumm.config.RateLimitTestConfig;
import org.springframework.context.annotation.Import;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

@WebMvcTest(
        value = MemoryController.class,
        properties = "spring.data.web.pageable.serialization-mode=via-dto"
)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, RateLimitTestConfig.class})
class MemoryControllerTest {

    @Autowired
    private MockMvcTester mockMvc;

    @MockitoBean
    private MemoryService service;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private UUID userID;
    private UUID memoryID;
    private MockMultipartFile photo;

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 10);
    private static final PageRequest SECOND_PAGE = PageRequest.of(1, 10);

    private static final String TITLE = "Uma memória de outono";
    private static final String DESCRIPTION = "Um dia especial.";
    private static final String PHOTO_URL = "https://example.com/photo.jpg";

    @BeforeEach
    void setUp() {
        userID = UUID.randomUUID();
        memoryID = UUID.randomUUID();

        photo = new MockMultipartFile(
                "photo",
                "photo.jpg",
                "image/jpeg",
                new byte[]{1, 2, 3}
        );
    }

    private MemoryResponseDTO createMemoryResponse() {
        return new MemoryResponseDTO(
                memoryID,
                null,
                TITLE,
                PHOTO_URL,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                false,
                0L,
                0L,
                0L,
                false,
                false,
                false,
                LocalDateTime.now(),
                Set.of()
        );
    }

    @Test
    void shouldPublishMemorySuccessfully() {
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.publish(
                eq(userID),
                eq(TITLE),
                any(MultipartFile.class),
                eq(DESCRIPTION),
                eq(PrivacyTypes.PUBLIC),
                isNull()
        )).thenReturn(expected);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(201);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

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

        verify(service).publish(
                eq(userID),
                eq(TITLE),
                any(MultipartFile.class),
                eq(DESCRIPTION),
                eq(PrivacyTypes.PUBLIC),
                isNull()
        );
    }

    @Test
    void shouldPublishMemoryWithTags() {
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.publish(
                eq(userID),
                eq(TITLE),
                any(MultipartFile.class),
                eq(DESCRIPTION),
                eq(PrivacyTypes.PUBLIC),
                eq(Set.of(1, 2))
        )).thenReturn(expected);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .param("tagIds", "1", "2")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(201);

        verify(service).publish(
                eq(userID),
                eq(TITLE),
                any(MultipartFile.class),
                eq(DESCRIPTION),
                eq(PrivacyTypes.PUBLIC),
                eq(Set.of(1, 2))
        );
    }

    @Test
    void shouldPublishPrivateMemorySuccessfully() {
        MemoryResponseDTO expected = new MemoryResponseDTO(
                memoryID,
                null,
                TITLE,
                PHOTO_URL,
                DESCRIPTION,
                PrivacyTypes.PRIVATE,
                false,
                0L,
                0L,
                0L,
                false,
                false,
                false,
                LocalDateTime.now(),
                Set.of()
        );

        when(service.publish(
                eq(userID),
                eq(TITLE),
                any(MultipartFile.class),
                eq(DESCRIPTION),
                eq(PrivacyTypes.PRIVATE),
                isNull()
        )).thenReturn(expected);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "PRIVATE")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(201);

        assertThat(result).bodyJson()
                .extractingPath("$.visibility")
                .isEqualTo("PRIVATE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    void shouldRejectBlankMemoryTitle(String title) {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", title)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectMissingMemoryTitle() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectMemoryTitleExceedingLimit() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", "a".repeat(101))
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    void shouldRejectBlankMemoryDescription(String description) {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", description)
                .param("visibility", "PUBLIC")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectMissingMemoryDescription() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("visibility", "PUBLIC")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectMemoryDescriptionExceedingLimit() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", "a".repeat(1001))
                .param("visibility", "PUBLIC")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectMissingMemoryPhoto() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectMissingMemoryVisibility() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectInvalidMemoryVisibility() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "INVALID")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectInvalidTagIdsWhenPublishingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .param("tagIds", "invalid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturnNotFoundWhenPublishingUserDoesNotExist() {
        when(service.publish(
                eq(userID),
                eq(TITLE),
                any(MultipartFile.class),
                eq(DESCRIPTION),
                eq(PrivacyTypes.PUBLIC),
                isNull()
        )).thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);
    }

    @Test
    void shouldReturnBadRequestWhenPublishingWithNonexistentTags() {
        when(service.publish(
                eq(userID),
                eq(TITLE),
                any(MultipartFile.class),
                eq(DESCRIPTION),
                eq(PrivacyTypes.PUBLIC),
                eq(Set.of(99))
        )).thenThrow(
                new IllegalArgumentException("Uma ou mais tags não existem")
        );

        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .param("tagIds", "99")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("Uma ou mais tags não existem");
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenPublishingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/publish")
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldFindMemoryByIDSuccessfully() {
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.findMemoryByID(memoryID, userID))
                .thenReturn(expected);

        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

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

        verify(service).findMemoryByID(memoryID, userID);
    }

    @Test
    void shouldReturnNotFoundWhenMemoryDoesNotExist() {
        when(service.findMemoryByID(memoryID, userID))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).findMemoryByID(memoryID, userID);
    }

    @Test
    void shouldRejectInvalidMemoryID() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/invalid-uuid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenFindingMemory() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    private UserMemoryResponse createUserMemoryResponse(
            UUID id,
            boolean favorited
    ) {
        return new UserMemoryResponse(
                id,
                null,
                TITLE,
                PHOTO_URL,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                false,
                0L,
                0L,
                0L,
                false,
                false,
                favorited,
                LocalDateTime.now(),
                Set.of()
        );
    }

    private void assertPageMetadata(
            MvcTestResult result,
            int number,
            int totalElements,
            int totalPages
    ) {
        assertThat(result).bodyJson()
                .extractingPath("$.page.number")
                .isEqualTo(number);

        assertThat(result).bodyJson()
                .extractingPath("$.page.size")
                .isEqualTo(10);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalElements")
                .isEqualTo(totalElements);

        assertThat(result).bodyJson()
                .extractingPath("$.page.totalPages")
                .isEqualTo(totalPages);
    }

    @Test
    void shouldGetAllUserMemoriesSuccessfully() {
        UUID secondMemoryID = UUID.randomUUID();

        UserMemoryResponse first = createUserMemoryResponse(memoryID, true);
        UserMemoryResponse second = createUserMemoryResponse(secondMemoryID, false);

        when(service.getAllUserMemories(userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(first, second), FIRST_PAGE, 2));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 0, 2, 1);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(
                        memoryID.toString(),
                        secondMemoryID.toString()
                );

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].favorited")
                .asArray()
                .containsExactly(true, false);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].title")
                .asArray()
                .containsExactly(TITLE, TITLE);

        verify(service).getAllUserMemories(userID, FIRST_PAGE);
    }

    @Test
    void shouldReturnEmptyPageWhenUserHasNoMemories() {
        when(service.getAllUserMemories(userID, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson().extractingPath("$.content").asArray().isEmpty();
        assertPageMetadata(result, 0, 0, 0);

        verify(service).getAllUserMemories(userID, FIRST_PAGE);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingUserMemories() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/me")
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldGetAllUserProfileMemoriesSuccessfully() {
        UUID profileUserID = UUID.randomUUID();
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.getAllUserProfileMemories(profileUserID, userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), FIRST_PAGE, 1));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}", profileUserID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 0, 1, 1);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].title")
                .isEqualTo(TITLE);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].description")
                .isEqualTo(DESCRIPTION);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].visibility")
                .isEqualTo("PUBLIC");

        verify(service).getAllUserProfileMemories(profileUserID, userID, FIRST_PAGE);
    }

    @Test
    void shouldGetOwnProfileMemoriesSuccessfully() {
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.getAllUserProfileMemories(userID, userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), FIRST_PAGE, 1));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}", userID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 0, 1, 1);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].uuid")
                .isEqualTo(memoryID.toString());

        verify(service).getAllUserProfileMemories(userID, userID, FIRST_PAGE);
    }

    @Test
    void shouldReturnEmptyPageWhenProfileHasNoVisibleMemories() {
        UUID profileUserID = UUID.randomUUID();

        when(service.getAllUserProfileMemories(profileUserID, userID, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}", profileUserID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson().extractingPath("$.content").asArray().isEmpty();
        assertPageMetadata(result, 0, 0, 0);

        verify(service).getAllUserProfileMemories(profileUserID, userID, FIRST_PAGE);
    }

    @Test
    void shouldReturnNotFoundWhenProfileUserDoesNotExist() {
        UUID profileUserID = UUID.randomUUID();

        when(service.getAllUserProfileMemories(profileUserID, userID, FIRST_PAGE))
                .thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}", profileUserID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).getAllUserProfileMemories(profileUserID, userID, FIRST_PAGE);
    }

    @Test
    void shouldRejectInvalidProfileUserID() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/invalid-uuid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingProfileMemories() {
        UUID profileUserID = UUID.randomUUID();

        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}", profileUserID)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldGetAllMemoriesSuccessfully() {
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.getAllMemories(userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), FIRST_PAGE, 1));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/for-you")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 0, 1, 1);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].title")
                .isEqualTo(TITLE);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].description")
                .isEqualTo(DESCRIPTION);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].photo")
                .isEqualTo(PHOTO_URL);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].visibility")
                .isEqualTo("PUBLIC");

        verify(service).getAllMemories(userID, FIRST_PAGE);
    }

    @Test
    void shouldReturnEmptyPageWhenForYouFeedHasNoMemories() {
        when(service.getAllMemories(userID, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/for-you")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson().extractingPath("$.content").asArray().isEmpty();
        assertPageMetadata(result, 0, 0, 0);

        verify(service).getAllMemories(userID, FIRST_PAGE);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingForYouFeed() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/for-you")
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldGetAllFollowingMemoriesSuccessfully() {
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.getAllFollowingMemories(userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), FIRST_PAGE, 1));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/following")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 0, 1, 1);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].title")
                .isEqualTo(TITLE);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].description")
                .isEqualTo(DESCRIPTION);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].photo")
                .isEqualTo(PHOTO_URL);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].visibility")
                .isEqualTo("PUBLIC");

        verify(service).getAllFollowingMemories(userID, FIRST_PAGE);
    }

    @Test
    void shouldReturnEmptyPageWhenFollowingFeedHasNoMemories() {
        when(service.getAllFollowingMemories(userID, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/following")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson().extractingPath("$.content").asArray().isEmpty();
        assertPageMetadata(result, 0, 0, 0);

        verify(service).getAllFollowingMemories(userID, FIRST_PAGE);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingFollowingFeed() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/following")
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldGetAllUserFavoriteMemoriesSuccessfully() {
        UserMemoryResponse expected = createUserMemoryResponse(memoryID, true);

        when(service.getAllUserFavoriteMemories(userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), FIRST_PAGE, 1));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/favorites")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 0, 1, 1);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].title")
                .isEqualTo(TITLE);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].favorited")
                .isEqualTo(true);

        verify(service).getAllUserFavoriteMemories(userID, FIRST_PAGE);
    }

    @Test
    void shouldReturnEmptyPageWhenUserHasNoFavoriteMemories() {
        when(service.getAllUserFavoriteMemories(userID, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/favorites")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson().extractingPath("$.content").asArray().isEmpty();
        assertPageMetadata(result, 0, 0, 0);

        verify(service).getAllUserFavoriteMemories(userID, FIRST_PAGE);
    }

    @Test
    void shouldReturnNotFoundWhenFavoriteMemoriesUserDoesNotExist() {
        when(service.getAllUserFavoriteMemories(userID, FIRST_PAGE))
                .thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/favorites")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).getAllUserFavoriteMemories(userID, FIRST_PAGE);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingFavoriteMemories() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/favorites")
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldGetAllUserPinnedMemoriesSuccessfully() {
        UserMemoryResponse expected = new UserMemoryResponse(
                memoryID,
                null,
                TITLE,
                PHOTO_URL,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                true,
                0L,
                0L,
                0L,
                false,
                false,
                false,
                LocalDateTime.now(),
                Set.of()
        );

        when(service.getAllUserPinnedMemories(userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), FIRST_PAGE, 1));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/pinned")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 0, 1, 1);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].title")
                .isEqualTo(TITLE);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].pinned")
                .isEqualTo(true);

        assertThat(result).bodyJson()
                .extractingPath("$.content[0].favorited")
                .isEqualTo(false);

        verify(service).getAllUserPinnedMemories(userID, FIRST_PAGE);
    }

    @Test
    void shouldReturnEmptyPageWhenUserHasNoPinnedMemories() {
        when(service.getAllUserPinnedMemories(userID, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/pinned")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson().extractingPath("$.content").asArray().isEmpty();
        assertPageMetadata(result, 0, 0, 0);

        verify(service).getAllUserPinnedMemories(userID, FIRST_PAGE);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingPinnedMemories() {
        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/pinned")
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldGetSecondPageOfUserMemories() {
        UserMemoryResponse expected = createUserMemoryResponse(memoryID, true);

        when(service.getAllUserMemories(userID, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), SECOND_PAGE, 11));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me?page=1&size=50")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 1, 11, 2);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(memoryID.toString());

        verify(service).getAllUserMemories(userID, SECOND_PAGE);
    }

    @Test
    void shouldGetSecondPageOfProfileMemories() {
        UUID profileUserID = UUID.randomUUID();
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.getAllUserProfileMemories(profileUserID, userID, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), SECOND_PAGE, 11));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/user/{userID}?page=1&size=50", profileUserID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 1, 11, 2);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(memoryID.toString());

        verify(service).getAllUserProfileMemories(profileUserID, userID, SECOND_PAGE);
    }

    @Test
    void shouldGetSecondPageOfForYouFeed() {
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.getAllMemories(userID, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), SECOND_PAGE, 11));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/for-you?page=1&size=50")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 1, 11, 2);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(memoryID.toString());

        verify(service).getAllMemories(userID, SECOND_PAGE);
    }

    @Test
    void shouldGetSecondPageOfFollowingFeed() {
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.getAllFollowingMemories(userID, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), SECOND_PAGE, 11));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/following?page=1&size=50")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 1, 11, 2);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(memoryID.toString());

        verify(service).getAllFollowingMemories(userID, SECOND_PAGE);
    }

    @Test
    void shouldGetSecondPageOfFavoriteMemories() {
        UserMemoryResponse expected = createUserMemoryResponse(memoryID, true);

        when(service.getAllUserFavoriteMemories(userID, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), SECOND_PAGE, 11));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/favorites?page=1&size=50")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 1, 11, 2);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(memoryID.toString());

        verify(service).getAllUserFavoriteMemories(userID, SECOND_PAGE);
    }

    @Test
    void shouldGetSecondPageOfPinnedMemories() {
        UserMemoryResponse expected = new UserMemoryResponse(
                memoryID, null, TITLE, PHOTO_URL, DESCRIPTION,
                PrivacyTypes.PUBLIC, true, 0L, 0L, 0L,
                false, false, false, LocalDateTime.now(), Set.of()
        );

        when(service.getAllUserPinnedMemories(userID, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(expected), SECOND_PAGE, 11));

        MvcTestResult result = mockMvc.get()
                .uri("/memories/me/pinned?page=1&size=50")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);
        assertPageMetadata(result, 1, 11, 2);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactly(memoryID.toString());

        verify(service).getAllUserPinnedMemories(userID, SECOND_PAGE);
    }

    @Test
    void shouldUpdateMemorySuccessfully() {
        UserMemoryResponse expected = createUserMemoryResponse(memoryID, true);

        when(service.updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        )).thenReturn(expected);

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .file(photo)
                .param("title", TITLE)
                .param("description", DESCRIPTION)
                .param("visibility", "PUBLIC")
                .param("tagIds", "1", "2")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.title")
                .isEqualTo(TITLE);

        assertThat(result).bodyJson()
                .extractingPath("$.description")
                .isEqualTo(DESCRIPTION);

        assertThat(result).bodyJson()
                .extractingPath("$.favorited")
                .isEqualTo(true);

        ArgumentCaptor<UpdateMemoryDTO> captor =
                ArgumentCaptor.forClass(UpdateMemoryDTO.class);

        verify(service).updateMemory(
                eq(userID),
                eq(memoryID),
                captor.capture()
        );

        UpdateMemoryDTO dto = captor.getValue();

        assertThat(dto.title()).isEqualTo(TITLE);
        assertThat(dto.description()).isEqualTo(DESCRIPTION);
        assertThat(dto.visibility()).isEqualTo(PrivacyTypes.PUBLIC);
        assertThat(dto.tagIds()).containsExactlyInAnyOrder(1, 2);
        assertThat(dto.photo()).isNotNull();
        assertThat(dto.photo().getOriginalFilename()).isEqualTo("photo.jpg");
        assertThat(dto.photo().getContentType()).isEqualTo("image/jpeg");
    }

    @Test
    void shouldUpdateOnlyMemoryTitle() {
        UserMemoryResponse expected = createUserMemoryResponse(memoryID, false);

        when(service.updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        )).thenReturn(expected);

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("title", TITLE)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        ArgumentCaptor<UpdateMemoryDTO> captor =
                ArgumentCaptor.forClass(UpdateMemoryDTO.class);

        verify(service).updateMemory(
                eq(userID),
                eq(memoryID),
                captor.capture()
        );

        UpdateMemoryDTO dto = captor.getValue();

        assertThat(dto.title()).isEqualTo(TITLE);
        assertThat(dto.description()).isNull();
        assertThat(dto.photo()).isNull();
        assertThat(dto.visibility()).isNull();
        assertThat(dto.tagIds()).isNull();
    }

    @Test
    void shouldAcceptEmptyMemoryUpdate() {
        UserMemoryResponse expected = createUserMemoryResponse(memoryID, false);

        when(service.updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        )).thenReturn(expected);

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        ArgumentCaptor<UpdateMemoryDTO> captor =
                ArgumentCaptor.forClass(UpdateMemoryDTO.class);

        verify(service).updateMemory(
                eq(userID),
                eq(memoryID),
                captor.capture()
        );

        UpdateMemoryDTO dto = captor.getValue();

        assertThat(dto.title()).isNull();
        assertThat(dto.description()).isNull();
        assertThat(dto.photo()).isNull();
        assertThat(dto.visibility()).isNull();
        assertThat(dto.tagIds()).isNull();
    }

    @Test
    void shouldRejectInvalidVisibilityWhenUpdatingMemory() {
        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("visibility", "INVALID")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectInvalidTagIdsWhenUpdatingMemory() {
        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("tagIds", "invalid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturnBadRequestWhenUpdatingMemoryWithInvalidTitle() {
        when(service.updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        )).thenThrow(new InvalidTitleException("Título inválido"));

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("title", "")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("Título inválido");

        verify(service).updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        );
    }

    @Test
    void shouldReturnBadRequestWhenUpdatingMemoryWithInvalidDescription() {
        when(service.updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        )).thenThrow(new InvalidDescriptionException("Descrição inválida"));

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("description", "")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("Descrição inválida");

        verify(service).updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        );
    }

    @Test
    void shouldReturnBadRequestWhenUpdatingMemoryWithNonexistentTags() {
        when(service.updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        )).thenThrow(
                new IllegalArgumentException("Uma ou mais tags não existem")
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("tagIds", "99")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("Uma ou mais tags não existem");
    }

    @Test
    void shouldReturnNotFoundWhenUpdatingNonexistentMemory() {
        when(service.updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        )).thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("title", TITLE)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        );
    }

    @Test
    void shouldReturnForbiddenWhenUpdatingAnotherUsersMemory() {
        when(service.updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        )).thenThrow(new AccessDeniedException("Acesso negado"));

        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("title", TITLE)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(403);

        verify(service).updateMemory(
                eq(userID),
                eq(memoryID),
                any(UpdateMemoryDTO.class)
        );
    }

    @Test
    void shouldRejectInvalidMemoryIDWhenUpdatingMemory() {
        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/invalid-uuid")
                .multipart()
                .param("title", TITLE)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenUpdatingMemory() {
        MvcTestResult result = mockMvc.patch()
                .uri("/memories/me/{memoryID}", memoryID)
                .multipart()
                .param("title", TITLE)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldDeleteMemorySuccessfully() {
        MvcTestResult result = mockMvc.delete()
                .uri("/memories/me/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(204);

        assertThat(result.getResponse().getContentAsByteArray())
                .isEmpty();

        verify(service).deleteMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenDeletingNonexistentMemory() {
        doThrow(new MemoryNotFoundException())
                .when(service).deleteMemory(userID, memoryID);

        MvcTestResult result = mockMvc.delete()
                .uri("/memories/me/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).deleteMemory(userID, memoryID);
    }

    @Test
    void shouldReturnForbiddenWhenDeletingAnotherUsersMemory() {
        doThrow(new AccessDeniedException("Acesso negado"))
                .when(service).deleteMemory(userID, memoryID);

        MvcTestResult result = mockMvc.delete()
                .uri("/memories/me/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(403);

        verify(service).deleteMemory(userID, memoryID);
    }

    @Test
    void shouldRejectInvalidMemoryIDWhenDeletingMemory() {
        MvcTestResult result = mockMvc.delete()
                .uri("/memories/me/invalid-uuid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenDeletingMemory() {
        MvcTestResult result = mockMvc.delete()
                .uri("/memories/me/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldLikeMemorySuccessfully() {
        MemoryResponseDTO expected = new MemoryResponseDTO(
                memoryID,
                null,
                TITLE,
                PHOTO_URL,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                false,
                1L,
                0L,
                0L,
                true,
                false,
                false,
                LocalDateTime.now(),
                Set.of()
        );

        when(service.likeMemory(userID, memoryID))
                .thenReturn(expected);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/like/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.liked")
                .isEqualTo(true);

        assertThat(result).bodyJson()
                .extractingPath("$.likesCount")
                .isEqualTo(1);

        verify(service).likeMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenLikingNonexistentMemory() {
        when(service.likeMemory(userID, memoryID))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/like/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).likeMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenLikingUserDoesNotExist() {
        when(service.likeMemory(userID, memoryID))
                .thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/like/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).likeMemory(userID, memoryID);
    }

    @Test
    void shouldRejectInvalidMemoryIDWhenLikingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/like/invalid-uuid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenLikingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/like/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldUnlikeMemorySuccessfully() {
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.unlikeMemory(userID, memoryID))
                .thenReturn(expected);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/unlike/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.liked")
                .isEqualTo(false);

        assertThat(result).bodyJson()
                .extractingPath("$.likesCount")
                .isEqualTo(0);

        verify(service).unlikeMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenUnlikingNonexistentMemory() {
        when(service.unlikeMemory(userID, memoryID))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/unlike/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).unlikeMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenUnlikingUserDoesNotExist() {
        when(service.unlikeMemory(userID, memoryID))
                .thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/unlike/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).unlikeMemory(userID, memoryID);
    }

    @Test
    void shouldRejectInvalidMemoryIDWhenUnlikingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/unlike/invalid-uuid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenUnlikingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/unlike/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldAutumnHypeMemorySuccessfully() {
        MemoryResponseDTO expected = new MemoryResponseDTO(
                memoryID,
                null,
                TITLE,
                PHOTO_URL,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                false,
                0L,
                1L,
                0L,
                false,
                true,
                false,
                LocalDateTime.now(),
                Set.of()
        );

        when(service.autumnHypeMemory(userID, memoryID))
                .thenReturn(expected);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/autumn-hype/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.autumnHyped")
                .isEqualTo(true);

        assertThat(result).bodyJson()
                .extractingPath("$.autumnHypesCount")
                .isEqualTo(1);

        verify(service).autumnHypeMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenAutumnHypingNonexistentMemory() {
        when(service.autumnHypeMemory(userID, memoryID))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/autumn-hype/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).autumnHypeMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenAutumnHypingUserDoesNotExist() {
        when(service.autumnHypeMemory(userID, memoryID))
                .thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/autumn-hype/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).autumnHypeMemory(userID, memoryID);
    }

    @Test
    void shouldRejectInvalidMemoryIDWhenAutumnHypingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/autumn-hype/invalid-uuid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenAutumnHypingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/autumn-hype/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldUndoAutumnHypeMemorySuccessfully() {
        MemoryResponseDTO expected = createMemoryResponse();

        when(service.undoAutumnHypeMemory(userID, memoryID))
                .thenReturn(expected);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/undo-hype/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.autumnHyped")
                .isEqualTo(false);

        assertThat(result).bodyJson()
                .extractingPath("$.autumnHypesCount")
                .isEqualTo(0);

        verify(service).undoAutumnHypeMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenUndoingHypeFromNonexistentMemory() {
        when(service.undoAutumnHypeMemory(userID, memoryID))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/undo-hype/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).undoAutumnHypeMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenUndoingHypeUserDoesNotExist() {
        when(service.undoAutumnHypeMemory(userID, memoryID))
                .thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/undo-hype/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).undoAutumnHypeMemory(userID, memoryID);
    }

    @Test
    void shouldRejectInvalidMemoryIDWhenUndoingAutumnHype() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/undo-hype/invalid-uuid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenUndoingAutumnHype() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/undo-hype/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldFavoriteMemorySuccessfully() {
        UserMemoryResponse expected = createUserMemoryResponse(memoryID, true);

        when(service.favoriteMemory(userID, memoryID))
                .thenReturn(expected);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.favorited")
                .isEqualTo(true);

        verify(service).favoriteMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenFavoritingNonexistentMemory() {
        when(service.favoriteMemory(userID, memoryID))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).favoriteMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenFavoritingUserDoesNotExist() {
        when(service.favoriteMemory(userID, memoryID))
                .thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).favoriteMemory(userID, memoryID);
    }

    @Test
    void shouldRejectInvalidMemoryIDWhenFavoritingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/favorite/invalid-uuid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenFavoritingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/favorite/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldUnfavoriteMemorySuccessfully() {
        UserMemoryResponse expected = createUserMemoryResponse(memoryID, false);

        when(service.unfavoriteMemory(userID, memoryID))
                .thenReturn(expected);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/unfavorite/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.favorited")
                .isEqualTo(false);

        verify(service).unfavoriteMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenUnfavoritingNonexistentMemory() {
        when(service.unfavoriteMemory(userID, memoryID))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/unfavorite/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).unfavoriteMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenUnfavoritingUserDoesNotExist() {
        when(service.unfavoriteMemory(userID, memoryID))
                .thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/unfavorite/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).unfavoriteMemory(userID, memoryID);
    }

    @Test
    void shouldRejectInvalidMemoryIDWhenUnfavoritingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/unfavorite/invalid-uuid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenUnfavoritingMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/unfavorite/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldPinMemorySuccessfully() {
        UserMemoryResponse expected = new UserMemoryResponse(
                memoryID,
                null,
                TITLE,
                PHOTO_URL,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                true,
                0L,
                0L,
                0L,
                false,
                false,
                false,
                LocalDateTime.now(),
                Set.of()
        );

        when(service.pinMemory(userID, memoryID))
                .thenReturn(expected);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/pin/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.pinned")
                .isEqualTo(true);

        verify(service).pinMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenPinningNonexistentMemory() {
        when(service.pinMemory(userID, memoryID))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/pin/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).pinMemory(userID, memoryID);
    }

    @Test
    void shouldReturnForbiddenWhenPinningAnotherUsersMemory() {
        when(service.pinMemory(userID, memoryID))
                .thenThrow(new AccessDeniedException("Acesso negado"));

        MvcTestResult result = mockMvc.post()
                .uri("/memories/pin/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(403);

        verify(service).pinMemory(userID, memoryID);
    }

    @Test
    void shouldRejectInvalidMemoryIDWhenPinningMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/pin/invalid-uuid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenPinningMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/pin/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }

    @Test
    void shouldUnpinMemorySuccessfully() {
        UserMemoryResponse expected = createUserMemoryResponse(memoryID, true);

        when(service.unpinMemory(userID, memoryID))
                .thenReturn(expected);

        MvcTestResult result = mockMvc.post()
                .uri("/memories/unpin/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(200);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.pinned")
                .isEqualTo(false);

        assertThat(result).bodyJson()
                .extractingPath("$.favorited")
                .isEqualTo(true);

        verify(service).unpinMemory(userID, memoryID);
    }

    @Test
    void shouldReturnNotFoundWhenUnpinningNonexistentMemory() {
        when(service.unpinMemory(userID, memoryID))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/memories/unpin/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(404);

        verify(service).unpinMemory(userID, memoryID);
    }

    @Test
    void shouldReturnForbiddenWhenUnpinningAnotherUsersMemory() {
        when(service.unpinMemory(userID, memoryID))
                .thenThrow(new AccessDeniedException("Acesso negado"));

        MvcTestResult result = mockMvc.post()
                .uri("/memories/unpin/{memoryID}", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(403);

        verify(service).unpinMemory(userID, memoryID);
    }

    @Test
    void shouldRejectInvalidMemoryIDWhenUnpinningMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/unpin/invalid-uuid")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenUnpinningMemory() {
        MvcTestResult result = mockMvc.post()
                .uri("/memories/unpin/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(401);

        verifyNoInteractions(service);
    }
}
