package com.memoriumm.controllers;

import com.memoriumm.config.SecurityConfig;
import com.memoriumm.dtos.CommentResponseDTO;
import com.memoriumm.dtos.CreateCommentDTO;
import com.memoriumm.dtos.UpdateCommentDTO;
import com.memoriumm.dtos.UserResponseDTO;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.exception.CommentNotFoundException;
import com.memoriumm.exception.GlobalExceptionHandler;
import com.memoriumm.exception.MemoryNotFoundException;
import com.memoriumm.exception.UserNotFoundException;
import com.memoriumm.services.CommentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.boot.test.context.TestConfiguration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import com.memoriumm.config.RateLimitTestConfig;
import org.springframework.context.annotation.Import;

@WebMvcTest(CommentController.class)
@Import({
        SecurityConfig.class,
        GlobalExceptionHandler.class,
        CommentControllerTest.PageSerializationConfig.class,
        RateLimitTestConfig.class
})
class CommentControllerTest {

    @TestConfiguration(proxyBeanMethods = false)
    @EnableSpringDataWebSupport(pageSerializationMode = EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO)
    static class PageSerializationConfig {
    }

    @Autowired
    private MockMvcTester mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CommentService service;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private UUID userID;
    private UUID memoryID;
    private UUID commentID;

    private static final String TEXT =
            "Uma memória maravilhosa!";

    private static final String UPDATED_TEXT =
            "Uma lembrança especial!";

    private static final String INVALID_TEXT_MESSAGE =
            "O comentário deve conter entre 1 e 500 caracteres.";

    @BeforeEach
    void setUp() {
        userID = UUID.randomUUID();
        memoryID = UUID.randomUUID();
        commentID = UUID.randomUUID();
    }

    private CommentResponseDTO createCommentResponse(
            UUID id,
            String text
    ) {
        UserResponseDTO author = new UserResponseDTO(
                userID,
                "Maria Silva",
                "mariasilva",
                null,
                null,
                PrivacyTypes.PUBLIC,
                LocalDateTime.now(),
                0,
                0
        );

        return new CommentResponseDTO(
                id,
                author,
                memoryID,
                text,
                LocalDateTime.now()
        );
    }

    @Test
    void shouldPublishCommentSuccessfully() throws Exception {
        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        CommentResponseDTO response =
                createCommentResponse(commentID, TEXT);

        when(service.publish(userID, memoryID, TEXT))
                .thenReturn(response);

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(commentID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.memoryID")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.text")
                .isEqualTo(TEXT);

        assertThat(result).bodyJson()
                .extractingPath("$.author.uuid")
                .isEqualTo(userID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.author.username")
                .isEqualTo("mariasilva");

        assertThat(result).bodyJson()
                .extractingPath("$.createdAt")
                .isNotNull();

        verify(service).publish(userID, memoryID, TEXT);
    }

    @Test
    void shouldPublishCommentWithOneCharacter() throws Exception {
        String text = "A";

        CreateCommentDTO dto = new CreateCommentDTO(text);

        CommentResponseDTO response =
                createCommentResponse(commentID, text);

        when(service.publish(userID, memoryID, text))
                .thenReturn(response);

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        assertThat(result).bodyJson()
                .extractingPath("$.text")
                .isEqualTo(text);

        verify(service).publish(userID, memoryID, text);
    }

    @Test
    void shouldPublishCommentWithMaximumAllowedLength()
            throws Exception {
        String text = "a".repeat(500);

        CreateCommentDTO dto = new CreateCommentDTO(text);

        CommentResponseDTO response =
                createCommentResponse(commentID, text);

        when(service.publish(userID, memoryID, text))
                .thenReturn(response);

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        assertThat(result).bodyJson()
                .extractingPath("$.text")
                .isEqualTo(text);

        verify(service).publish(userID, memoryID, text);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "\t", "\n"})
    void shouldRejectPublishingCommentWithInvalidText(
            String text
    ) throws Exception {
        CreateCommentDTO dto = new CreateCommentDTO(text);

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectPublishingCommentExceedingMaximumLength()
            throws Exception {
        CreateCommentDTO dto = new CreateCommentDTO(
                "a".repeat(501)
        );

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("O comentário deve ter até 500 caracteres");

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectPublishingCommentWithoutTextField() {
        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectPublishingCommentWithoutRequestBody() {
        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectPublishingCommentWithMalformedJson() {
        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectPublishingCommentWithInvalidMemoryID()
            throws Exception {
        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", "invalid-uuid")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturnNotFoundWhenPublishingCommentOnNonexistentMemory()
            throws Exception {
        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        when(service.publish(userID, memoryID, TEXT))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        verify(service).publish(userID, memoryID, TEXT);
    }

    @Test
    void shouldReturnNotFoundWhenPublishingCommentForNonexistentUser()
            throws Exception {
        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        when(service.publish(userID, memoryID, TEXT))
                .thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        verify(service).publish(userID, memoryID, TEXT);
    }

    @Test
    void shouldReturnBadRequestWhenServiceRejectsComment()
            throws Exception {
        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        when(service.publish(userID, memoryID, TEXT))
                .thenThrow(new IllegalArgumentException(
                        INVALID_TEXT_MESSAGE
                ));

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo(INVALID_TEXT_MESSAGE);

        verify(service).publish(userID, memoryID, TEXT);
    }

    @Test
    void shouldReturnForbiddenWhenServiceDeniesCommentPublication()
            throws Exception {
        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        when(service.publish(userID, memoryID, TEXT))
                .thenThrow(new AccessDeniedException("Acesso negado"));

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        verify(service).publish(userID, memoryID, TEXT);
    }

    @Test
    void shouldRejectUnauthenticatedCommentPublication()
            throws Exception {
        CreateCommentDTO dto = new CreateCommentDTO(TEXT);

        MvcTestResult result = mockMvc.post()
                .uri("/comments/publish/{memoryID}", memoryID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldUpdateCommentSuccessfully() throws Exception {
        UpdateCommentDTO dto = new UpdateCommentDTO(UPDATED_TEXT);

        CommentResponseDTO response =
                createCommentResponse(commentID, UPDATED_TEXT);

        when(service.updateComment(userID, commentID, dto))
                .thenReturn(response);

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.uuid")
                .isEqualTo(commentID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.text")
                .isEqualTo(UPDATED_TEXT);

        assertThat(result).bodyJson()
                .extractingPath("$.memoryID")
                .isEqualTo(memoryID.toString());

        assertThat(result).bodyJson()
                .extractingPath("$.author.uuid")
                .isEqualTo(userID.toString());

        verify(service).updateComment(userID, commentID, dto);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t", "\n"})
    void shouldReturnBadRequestWhenUpdatingCommentWithInvalidText(
            String text
    ) throws Exception {
        UpdateCommentDTO dto = new UpdateCommentDTO(text);

        when(service.updateComment(userID, commentID, dto))
                .thenThrow(new IllegalArgumentException(
                        INVALID_TEXT_MESSAGE
                ));

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo(INVALID_TEXT_MESSAGE);

        verify(service).updateComment(userID, commentID, dto);
    }

    @Test
    void shouldRejectUpdatingCommentExceedingMaximumLength()
            throws Exception {
        UpdateCommentDTO dto = new UpdateCommentDTO(
                "a".repeat(501)
        );

        when(service.updateComment(userID, commentID, dto))
                .thenThrow(new IllegalArgumentException(
                        INVALID_TEXT_MESSAGE
                ));

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo(INVALID_TEXT_MESSAGE);

        verify(service).updateComment(userID, commentID, dto);
    }

    @Test
    void shouldRejectUpdatingCommentWithoutTextField() {
        UpdateCommentDTO dto = new UpdateCommentDTO(null);

        when(service.updateComment(userID, commentID, dto))
                .thenThrow(new IllegalArgumentException(
                        INVALID_TEXT_MESSAGE
                ));

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verify(service).updateComment(userID, commentID, dto);
    }

    @Test
    void shouldRejectUpdatingCommentWithoutRequestBody() {
        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUpdatingCommentWithMalformedJson() {
        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUpdatingCommentWithInvalidUUID()
            throws Exception {
        UpdateCommentDTO dto = new UpdateCommentDTO(UPDATED_TEXT);

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", "invalid-uuid")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturnNotFoundWhenUpdatingNonexistentComment()
            throws Exception {
        UpdateCommentDTO dto = new UpdateCommentDTO(UPDATED_TEXT);

        when(service.updateComment(userID, commentID, dto))
                .thenThrow(new CommentNotFoundException());

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        verify(service).updateComment(userID, commentID, dto);
    }

    @Test
    void shouldReturnNotFoundWhenCommentMemoryIsInaccessible()
            throws Exception {
        UpdateCommentDTO dto = new UpdateCommentDTO(UPDATED_TEXT);

        when(service.updateComment(userID, commentID, dto))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        verify(service).updateComment(userID, commentID, dto);
    }

    @Test
    void shouldReturnForbiddenWhenUpdatingAnotherUsersComment()
            throws Exception {
        UpdateCommentDTO dto = new UpdateCommentDTO(UPDATED_TEXT);

        when(service.updateComment(userID, commentID, dto))
                .thenThrow(new AccessDeniedException("Acesso negado"));

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        verify(service).updateComment(userID, commentID, dto);
    }

    @Test
    void shouldRejectUnauthenticatedCommentUpdate()
            throws Exception {
        UpdateCommentDTO dto = new UpdateCommentDTO(UPDATED_TEXT);

        MvcTestResult result = mockMvc.patch()
                .uri("/comments/update/{commentID}", commentID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturnAllMemoryComments() {
        UUID secondCommentID = UUID.randomUUID();

        CommentResponseDTO firstComment =
                createCommentResponse(commentID, TEXT);

        CommentResponseDTO secondComment =
                createCommentResponse(secondCommentID, UPDATED_TEXT);

        when(service.getAllMemoryComments(eq(userID), eq(memoryID), any(Pageable.class)))
                .thenAnswer(invocation -> new PageImpl<>(List.of(firstComment, secondComment), invocation.getArgument(2, Pageable.class), 2));

        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].uuid")
                .asArray()
                .containsExactlyInAnyOrder(
                        commentID.toString(),
                        secondCommentID.toString()
                );

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].text")
                .asArray()
                .containsExactlyInAnyOrder(TEXT, UPDATED_TEXT);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].memoryID")
                .asArray()
                .containsExactly(
                        memoryID.toString(),
                        memoryID.toString()
                );

        verify(service).getAllMemoryComments(eq(userID), eq(memoryID), argThat(page -> page.getPageNumber() == 0));
    }

    @Test
    void shouldRequestNextCommentPage() {
        CommentResponseDTO comment = createCommentResponse(commentID, TEXT);

        when(service.getAllMemoryComments(eq(userID), eq(memoryID), any(Pageable.class)))
                .thenAnswer(invocation -> {
                    Pageable pageable = invocation.getArgument(2);
                    return new PageImpl<>(List.of(comment), pageable, pageable.getOffset() + 1);
                });

        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}?page=1", memoryID)
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.page.number").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.page.totalPages").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.content[*].uuid")
                .asArray().containsExactly(commentID.toString());

        verify(service).getAllMemoryComments(eq(userID), eq(memoryID),
                argThat(page -> page.getPageNumber() == 1));
    }

    @Test
    void shouldReturnEmptyPageWhenMemoryHasNoComments() {
        when(service.getAllMemoryComments(eq(userID), eq(memoryID), any(Pageable.class)))
                .thenAnswer(invocation -> Page.empty(invocation.getArgument(2, Pageable.class)));

        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson().extractingPath("$.content").asArray().isEmpty();
        assertThat(result).bodyJson().extractingPath("$.page.totalElements").isEqualTo(0);

        verify(service).getAllMemoryComments(eq(userID), eq(memoryID), argThat(page -> page.getPageNumber() == 0));
    }

    @Test
    void shouldReturnNotFoundWhenListingInaccessibleMemoryComments() {
        when(service.getAllMemoryComments(eq(userID), eq(memoryID), any(Pageable.class)))
                .thenThrow(new MemoryNotFoundException());

        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        verify(service).getAllMemoryComments(eq(userID), eq(memoryID), argThat(page -> page.getPageNumber() == 0));
    }

    @Test
    void shouldReturnForbiddenWhenServiceDeniesCommentListing() {
        when(service.getAllMemoryComments(eq(userID), eq(memoryID), any(Pageable.class)))
                .thenThrow(new AccessDeniedException("Acesso negado"));

        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        verify(service).getAllMemoryComments(eq(userID), eq(memoryID), argThat(page -> page.getPageNumber() == 0));
    }

    @Test
    void shouldRejectListingCommentsWithInvalidMemoryID() {
        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}", "invalid-uuid")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedCommentListing() {
        MvcTestResult result = mockMvc.get()
                .uri("/comments/memory/{memoryID}", memoryID)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldDeleteCommentSuccessfully() {
        MvcTestResult result = mockMvc.delete()
                .uri("/comments/delete/{commentID}", commentID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);

        verify(service).deleteComment(userID, commentID);
    }

    @Test
    void shouldReturnNotFoundWhenDeletingNonexistentComment() {
        doThrow(new CommentNotFoundException())
                .when(service)
                .deleteComment(userID, commentID);

        MvcTestResult result = mockMvc.delete()
                .uri("/comments/delete/{commentID}", commentID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        verify(service).deleteComment(userID, commentID);
    }

    @Test
    void shouldReturnNotFoundWhenDeletingCommentFromInaccessibleMemory() {
        doThrow(new MemoryNotFoundException())
                .when(service)
                .deleteComment(userID, commentID);

        MvcTestResult result = mockMvc.delete()
                .uri("/comments/delete/{commentID}", commentID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        verify(service).deleteComment(userID, commentID);
    }

    @Test
    void shouldReturnForbiddenWhenUserCannotDeleteComment() {
        doThrow(new AccessDeniedException(
                "Você não pode excluir este comentário."
        ))
                .when(service)
                .deleteComment(userID, commentID);

        MvcTestResult result = mockMvc.delete()
                .uri("/comments/delete/{commentID}", commentID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        verify(service).deleteComment(userID, commentID);
    }

    @Test
    void shouldRejectDeletingCommentWithInvalidUUID() {
        MvcTestResult result = mockMvc.delete()
                .uri("/comments/delete/{commentID}", "invalid-uuid")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedCommentDeletion() {
        MvcTestResult result = mockMvc.delete()
                .uri("/comments/delete/{commentID}", commentID)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

}
