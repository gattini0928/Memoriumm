package com.memoriumm.services;

import com.memoriumm.dtos.CommentResponseDTO;
import com.memoriumm.dtos.UpdateCommentDTO;
import com.memoriumm.entities.Comment;
import com.memoriumm.entities.Memory;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.exception.CommentNotFoundException;
import com.memoriumm.exception.MemoryNotFoundException;
import com.memoriumm.exception.UserNotFoundException;
import com.memoriumm.mappers.CommentMapper;
import com.memoriumm.repositories.CommentRepository;
import com.memoriumm.repositories.MemoryRepository;
import com.memoriumm.repositories.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CommentServiceTest {

    @Mock
    private CommentRepository repository;

    @Mock
    private CommentMapper mapper;

    @Mock
    private MemoryRepository memoryRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private CommentService service;

    private UUID userID;
    private UUID memoryID;
    private UUID commentID;

    private User user;
    private User anotherUser;
    private Memory memory;

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 10);

    private static final String TEXT = "Uma memória maravilhosa!";
    private static final String UPDATED_TEXT = "Uma lembrança especial!";
    private static final String INVALID_TEXT_MESSAGE =
            "O comentário deve conter entre 1 e 500 caracteres.";

    @BeforeEach
    void setUp() {
        userID = UUID.randomUUID();
        memoryID = UUID.randomUUID();
        commentID = UUID.randomUUID();

        user = createUser(userID, PrivacyTypes.PUBLIC);

        anotherUser = createUser(
                UUID.randomUUID(), PrivacyTypes.PUBLIC
        );

        memory = new Memory();
        memory.setUuid(memoryID);
        memory.setUser(user);
        memory.setVisibility(PrivacyTypes.PUBLIC);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private User createUser(
            UUID uuid,
            PrivacyTypes privacy
    ) {
        User newUser = new User();

        newUser.setUuid(uuid);
        newUser.setPrivacy(privacy);

        return newUser;
    }

    private void authenticateUser(UUID uuid) {
        Jwt jwt = mock(Jwt.class);

        JwtAuthenticationToken authentication =
                mock(JwtAuthenticationToken.class);

        when(jwt.getSubject()).thenReturn(uuid.toString());
        when(authentication.getToken()).thenReturn(jwt);

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }

    private Comment createComment(
            UUID uuid,
            User author,
            Memory memory,
            String text
    ) {
        Comment comment = new Comment();

        comment.setUuid(uuid);
        comment.setUser(author);
        comment.setMemory(memory);
        comment.setText(text);
        comment.setCreatedAt(LocalDateTime.now());

        return comment;
    }

    private CommentResponseDTO createCommentResponse(
            Comment comment
    ) {
        return new CommentResponseDTO(
                comment.getUuid(),
                null,
                comment.getMemory().getUuid(),
                comment.getText(),
                comment.getCreatedAt()
        );
    }

    private void prepareAuthenticatedUser() {
        authenticateUser(userID);

        when(userRepository.findById(userID))
                .thenReturn(Optional.of(user));
    }

    private void preparePublish() {
        prepareAuthenticatedUser();

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.of(memory));
    }

    private Comment prepareExistingComment() {
        authenticateUser(userID);

        Comment comment = createComment(
                commentID, user, memory, TEXT
        );

        when(repository.findById(commentID))
                .thenReturn(Optional.of(comment));

        return comment;
    }

    private CommentResponseDTO prepareSuccessfulPublish(
            String text
    ) {
        preparePublish();

        Comment savedComment = createComment(
                commentID, user, memory, text
        );

        CommentResponseDTO response =
                createCommentResponse(savedComment);

        when(repository.save(any(Comment.class)))
                .thenReturn(savedComment);

        when(mapper.toDTO(savedComment))
                .thenReturn(response);

        return response;
    }

    @Test
    void shouldPublishCommentSuccessfully() {
        CommentResponseDTO expected =
                prepareSuccessfulPublish(TEXT);

        CommentResponseDTO result = service.publish(
                userID, memoryID, TEXT
        );

        assertThat(result).isEqualTo(expected);

        ArgumentCaptor<Comment> captor =
                ArgumentCaptor.forClass(Comment.class);

        verify(repository).save(captor.capture());

        Comment savedComment = captor.getValue();

        assertThat(savedComment.getUser()).isEqualTo(user);
        assertThat(savedComment.getMemory()).isEqualTo(memory);
        assertThat(savedComment.getText()).isEqualTo(TEXT);

        verify(userRepository).findById(userID);
        verify(memoryRepository).findById(memoryID);
    }

    @Test
    void shouldPublishCommentWithOneCharacter() {
        String text = "A";

        CommentResponseDTO expected =
                prepareSuccessfulPublish(text);

        CommentResponseDTO result = service.publish(
                userID, memoryID, text
        );

        assertThat(result).isEqualTo(expected);

        ArgumentCaptor<Comment> captor =
                ArgumentCaptor.forClass(Comment.class);

        verify(repository).save(captor.capture());

        assertThat(captor.getValue().getText())
                .isEqualTo(text);
    }

    @Test
    void shouldPublishCommentWithMaximumAllowedLength() {
        String text = "a".repeat(500);

        CommentResponseDTO expected =
                prepareSuccessfulPublish(text);

        CommentResponseDTO result = service.publish(
                userID, memoryID, text
        );

        assertThat(result).isEqualTo(expected);

        ArgumentCaptor<Comment> captor =
                ArgumentCaptor.forClass(Comment.class);

        verify(repository).save(captor.capture());

        assertThat(captor.getValue().getText())
                .hasSize(500)
                .isEqualTo(text);
    }

    @Test
    void shouldPreserveOriginalCommentText() {
        String text = "  Uma memória especial!  ";

        CommentResponseDTO expected =
                prepareSuccessfulPublish(text);

        CommentResponseDTO result = service.publish(
                userID, memoryID, text
        );

        assertThat(result).isEqualTo(expected);

        ArgumentCaptor<Comment> captor =
                ArgumentCaptor.forClass(Comment.class);

        verify(repository).save(captor.capture());

        assertThat(captor.getValue().getText())
                .isEqualTo(text);
    }

    @Test
    void shouldPublishCommentOnAnotherUsersPublicMemory() {
        memory.setUser(anotherUser);

        CommentResponseDTO expected =
                prepareSuccessfulPublish(TEXT);

        CommentResponseDTO result = service.publish(
                userID, memoryID, TEXT
        );

        assertThat(result).isEqualTo(expected);

        verify(repository).save(any(Comment.class));
    }

    @Test
    void shouldPublishCommentOnOwnPrivateMemory() {
        memory.setVisibility(PrivacyTypes.PRIVATE);
        user.setPrivacy(PrivacyTypes.PRIVATE);

        CommentResponseDTO expected =
                prepareSuccessfulPublish(TEXT);

        CommentResponseDTO result = service.publish(
                userID, memoryID, TEXT
        );

        assertThat(result).isEqualTo(expected);

        verify(repository).save(any(Comment.class));
    }

    @Test
    void shouldPublishCommentOnPrivateAccountsPublicMemoryAsFollower() {
        anotherUser.setPrivacy(PrivacyTypes.PRIVATE);
        anotherUser.getFollowers().add(user);

        memory.setUser(anotherUser);

        CommentResponseDTO expected =
                prepareSuccessfulPublish(TEXT);

        CommentResponseDTO result = service.publish(
                userID, memoryID, TEXT
        );

        assertThat(result).isEqualTo(expected);

        verify(repository).save(any(Comment.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "\t", "\n"})
    void shouldRejectPublishingCommentWithInvalidText(
            String text
    ) {
        preparePublish();

        assertThatThrownBy(() -> service.publish(
                userID, memoryID, text
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(INVALID_TEXT_MESSAGE);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldRejectPublishingCommentExceedingMaximumLength() {
        preparePublish();

        String text = "a".repeat(501);

        assertThatThrownBy(() -> service.publish(
                userID, memoryID, text
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(INVALID_TEXT_MESSAGE);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldRejectPublishingCommentOnAnotherUsersPrivateMemory() {
        memory.setUser(anotherUser);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        preparePublish();

        assertThatThrownBy(() -> service.publish(
                userID, memoryID, TEXT
        ))
                .isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldRejectPublishingCommentOnPrivateMemoryEvenAsFollower() {
        anotherUser.getFollowers().add(user);

        memory.setUser(anotherUser);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        preparePublish();

        assertThatThrownBy(() -> service.publish(
                userID, memoryID, TEXT
        ))
                .isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldRejectPublishingCommentOnPrivateAccountsMemoryWithoutFollowing() {
        anotherUser.setPrivacy(PrivacyTypes.PRIVATE);

        memory.setUser(anotherUser);

        preparePublish();

        assertThatThrownBy(() -> service.publish(
                userID, memoryID, TEXT
        ))
                .isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldRejectPublishingCommentForNonexistentUser() {
        authenticateUser(userID);

        when(userRepository.findById(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.publish(
                userID, memoryID, TEXT
        ))
                .isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(
                memoryRepository, repository, mapper
        );
    }

    @Test
    void shouldRejectPublishingCommentOnNonexistentMemory() {
        prepareAuthenticatedUser();

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.publish(
                userID, memoryID, TEXT
        ))
                .isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldRejectUnauthenticatedCommentPublication() {
        assertThatThrownBy(() -> service.publish(
                userID, memoryID, TEXT
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(
                userRepository,
                memoryRepository,
                repository,
                mapper
        );
    }

    @Test
    void shouldRejectPublishingCommentWithDifferentAuthenticatedUser() {
        authenticateUser(anotherUser.getUuid());

        assertThatThrownBy(() -> service.publish(
                userID, memoryID, TEXT
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(
                userRepository,
                memoryRepository,
                repository,
                mapper
        );
    }

    private CommentResponseDTO prepareSuccessfulUpdate(
            String text
    ) {
        Comment comment = prepareExistingComment();

        CommentResponseDTO response = new CommentResponseDTO(
                commentID,
                null,
                memoryID,
                text,
                comment.getCreatedAt()
        );

        when(repository.save(comment))
                .thenReturn(comment);

        when(mapper.toDTO(comment))
                .thenReturn(response);

        return response;
    }

    @Test
    void shouldUpdateCommentSuccessfully() {
        CommentResponseDTO expected =
                prepareSuccessfulUpdate(UPDATED_TEXT);

        UpdateCommentDTO dto = new UpdateCommentDTO(
                UPDATED_TEXT
        );

        CommentResponseDTO result = service.updateComment(
                userID, commentID, dto
        );

        assertThat(result).isEqualTo(expected);

        ArgumentCaptor<Comment> captor =
                ArgumentCaptor.forClass(Comment.class);

        verify(repository).save(captor.capture());

        Comment updatedComment = captor.getValue();

        assertThat(updatedComment.getUuid()).isEqualTo(commentID);
        assertThat(updatedComment.getText()).isEqualTo(UPDATED_TEXT);
        assertThat(updatedComment.getUser()).isEqualTo(user);
        assertThat(updatedComment.getMemory()).isEqualTo(memory);

        verify(repository).findById(commentID);
        verify(mapper).toDTO(updatedComment);
    }

    @Test
    void shouldUpdateCommentWithOneCharacter() {
        String text = "A";

        CommentResponseDTO expected =
                prepareSuccessfulUpdate(text);

        CommentResponseDTO result = service.updateComment(
                userID, commentID, new UpdateCommentDTO(text)
        );

        assertThat(result).isEqualTo(expected);

        ArgumentCaptor<Comment> captor =
                ArgumentCaptor.forClass(Comment.class);

        verify(repository).save(captor.capture());

        assertThat(captor.getValue().getText())
                .isEqualTo(text);
    }

    @Test
    void shouldUpdateCommentWithMaximumAllowedLength() {
        String text = "a".repeat(500);

        CommentResponseDTO expected =
                prepareSuccessfulUpdate(text);

        CommentResponseDTO result = service.updateComment(
                userID, commentID, new UpdateCommentDTO(text)
        );

        assertThat(result).isEqualTo(expected);

        ArgumentCaptor<Comment> captor =
                ArgumentCaptor.forClass(Comment.class);

        verify(repository).save(captor.capture());

        assertThat(captor.getValue().getText())
                .hasSize(500)
                .isEqualTo(text);
    }

    @Test
    void shouldPreserveOriginalTextWhenUpdatingComment() {
        String text = "  Uma lembrança especial!  ";

        CommentResponseDTO expected =
                prepareSuccessfulUpdate(text);

        CommentResponseDTO result = service.updateComment(
                userID, commentID, new UpdateCommentDTO(text)
        );

        assertThat(result).isEqualTo(expected);

        ArgumentCaptor<Comment> captor =
                ArgumentCaptor.forClass(Comment.class);

        verify(repository).save(captor.capture());

        assertThat(captor.getValue().getText())
                .isEqualTo(text);
    }

    @Test
    void shouldUpdateCommentOnAnotherUsersPublicMemory() {
        memory.setUser(anotherUser);

        CommentResponseDTO expected =
                prepareSuccessfulUpdate(UPDATED_TEXT);

        CommentResponseDTO result = service.updateComment(
                userID,
                commentID,
                new UpdateCommentDTO(UPDATED_TEXT)
        );

        assertThat(result).isEqualTo(expected);

        verify(repository).save(any(Comment.class));
    }

    @Test
    void shouldUpdateCommentOnOwnPrivateMemory() {
        memory.setVisibility(PrivacyTypes.PRIVATE);
        user.setPrivacy(PrivacyTypes.PRIVATE);

        CommentResponseDTO expected =
                prepareSuccessfulUpdate(UPDATED_TEXT);

        CommentResponseDTO result = service.updateComment(
                userID,
                commentID,
                new UpdateCommentDTO(UPDATED_TEXT)
        );

        assertThat(result).isEqualTo(expected);

        verify(repository).save(any(Comment.class));
    }

    @Test
    void shouldUpdateCommentOnPrivateAccountsPublicMemoryAsFollower() {
        anotherUser.setPrivacy(PrivacyTypes.PRIVATE);
        anotherUser.getFollowers().add(user);

        memory.setUser(anotherUser);

        CommentResponseDTO expected =
                prepareSuccessfulUpdate(UPDATED_TEXT);

        CommentResponseDTO result = service.updateComment(
                userID,
                commentID,
                new UpdateCommentDTO(UPDATED_TEXT)
        );

        assertThat(result).isEqualTo(expected);

        verify(repository).save(any(Comment.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "\t", "\n"})
    void shouldRejectUpdatingCommentWithInvalidText(
            String text
    ) {
        Comment comment = prepareExistingComment();

        UpdateCommentDTO dto = new UpdateCommentDTO(text);

        assertThatThrownBy(() -> service.updateComment(
                userID, commentID, dto
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(INVALID_TEXT_MESSAGE);

        assertThat(comment.getText()).isEqualTo(TEXT);

        verify(repository, never()).save(any(Comment.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUpdatingCommentExceedingMaximumLength() {
        Comment comment = prepareExistingComment();

        UpdateCommentDTO dto = new UpdateCommentDTO(
                "a".repeat(501)
        );

        assertThatThrownBy(() -> service.updateComment(
                userID, commentID, dto
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(INVALID_TEXT_MESSAGE);

        assertThat(comment.getText()).isEqualTo(TEXT);

        verify(repository, never()).save(any(Comment.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUpdatingAnotherUsersComment() {
        authenticateUser(userID);

        memory.setUser(anotherUser);

        Comment comment = createComment(
                commentID, anotherUser, memory, TEXT
        );

        when(repository.findById(commentID))
                .thenReturn(Optional.of(comment));

        assertThatThrownBy(() -> service.updateComment(
                userID,
                commentID,
                new UpdateCommentDTO(UPDATED_TEXT)
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        assertThat(comment.getText()).isEqualTo(TEXT);

        verify(repository, never()).save(any(Comment.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectMemoryOwnerUpdatingAnotherUsersComment() {
        authenticateUser(userID);

        Comment comment = createComment(
                commentID, anotherUser, memory, TEXT
        );

        when(repository.findById(commentID))
                .thenReturn(Optional.of(comment));

        assertThatThrownBy(() -> service.updateComment(
                userID,
                commentID,
                new UpdateCommentDTO(UPDATED_TEXT)
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        assertThat(comment.getText()).isEqualTo(TEXT);

        verify(repository, never()).save(any(Comment.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUpdatingCommentWhenMemoryBecomesPrivate() {
        memory.setUser(anotherUser);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        Comment comment = prepareExistingComment();

        assertThatThrownBy(() -> service.updateComment(
                userID,
                commentID,
                new UpdateCommentDTO(UPDATED_TEXT)
        ))
                .isInstanceOf(MemoryNotFoundException.class);

        assertThat(comment.getText()).isEqualTo(TEXT);

        verify(repository, never()).save(any(Comment.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUpdatingCommentAfterLosingAccessToPrivateAccount() {
        anotherUser.setPrivacy(PrivacyTypes.PRIVATE);

        memory.setUser(anotherUser);

        Comment comment = prepareExistingComment();

        assertThatThrownBy(() -> service.updateComment(
                userID,
                commentID,
                new UpdateCommentDTO(UPDATED_TEXT)
        ))
                .isInstanceOf(MemoryNotFoundException.class);

        assertThat(comment.getText()).isEqualTo(TEXT);

        verify(repository, never()).save(any(Comment.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUpdatingNonexistentComment() {
        authenticateUser(userID);

        when(repository.findById(commentID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateComment(
                userID,
                commentID,
                new UpdateCommentDTO(UPDATED_TEXT)
        ))
                .isInstanceOf(CommentNotFoundException.class);

        verify(repository, never()).save(any(Comment.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedCommentUpdate() {
        assertThatThrownBy(() -> service.updateComment(
                userID,
                commentID,
                new UpdateCommentDTO(UPDATED_TEXT)
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(
                repository,
                mapper,
                memoryRepository,
                userRepository
        );
    }

    @Test
    void shouldRejectUpdatingCommentWithDifferentAuthenticatedUser() {
        authenticateUser(anotherUser.getUuid());

        assertThatThrownBy(() -> service.updateComment(
                userID,
                commentID,
                new UpdateCommentDTO(UPDATED_TEXT)
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(
                repository,
                mapper,
                memoryRepository,
                userRepository
        );
    }

    @Test
    void shouldReturnAllMemoryComments() {
        authenticateUser(userID);

        Comment firstComment = createComment(
                commentID, user, memory, TEXT
        );

        Comment secondComment = createComment(
                UUID.randomUUID(), anotherUser, memory, UPDATED_TEXT
        );

        CommentResponseDTO firstResponse =
                createCommentResponse(firstComment);

        CommentResponseDTO secondResponse =
                createCommentResponse(secondComment);

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(firstComment, secondComment), FIRST_PAGE, 2));

        when(mapper.toDTO(firstComment))
                .thenReturn(firstResponse);

        when(mapper.toDTO(secondComment))
                .thenReturn(secondResponse);

        Page<CommentResponseDTO> result =
                service.getAllMemoryComments(userID, memoryID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(
                firstResponse, secondResponse
        );
        assertThat(result.getTotalElements()).isEqualTo(2);
        assertThat(result.getTotalPages()).isEqualTo(1);
        assertThat(result.getNumber()).isZero();
        assertThat(result.getSize()).isEqualTo(FIRST_PAGE.getPageSize());

        verify(repository).findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, FIRST_PAGE);

        verify(mapper).toDTO(firstComment);
        verify(mapper).toDTO(secondComment);
        verifyNoInteractions(userRepository);
    }

    @Test
    void shouldReturnEmptyPageWhenMemoryHasNoComments() {
        authenticateUser(userID);

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        Page<CommentResponseDTO> result =
                service.getAllMemoryComments(userID, memoryID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getTotalPages()).isZero();
        assertThat(result.getNumber()).isZero();
        assertThat(result.getSize()).isEqualTo(FIRST_PAGE.getPageSize());

        verify(repository).findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, FIRST_PAGE);
        verifyNoInteractions(mapper, userRepository);
    }

    @Test
    void shouldReturnCommentsFromAnotherUsersPublicMemory() {
        authenticateUser(userID);

        memory.setUser(anotherUser);

        Comment comment = createComment(
                commentID, anotherUser, memory, TEXT
        );

        CommentResponseDTO response =
                createCommentResponse(comment);

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(comment), FIRST_PAGE, 1));

        when(mapper.toDTO(comment))
                .thenReturn(response);

        Page<CommentResponseDTO> result =
                service.getAllMemoryComments(userID, memoryID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(response);
        assertThat(result.getTotalElements()).isEqualTo(1);

        verify(repository).findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, FIRST_PAGE);
        verify(mapper).toDTO(comment);
        verifyNoInteractions(userRepository);
    }

    @Test
    void shouldReturnCommentsFromOwnPrivateMemory() {
        authenticateUser(userID);

        memory.setVisibility(PrivacyTypes.PRIVATE);
        user.setPrivacy(PrivacyTypes.PRIVATE);

        Comment comment = createComment(
                commentID, user, memory, TEXT
        );

        CommentResponseDTO response =
                createCommentResponse(comment);

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(comment), FIRST_PAGE, 1));

        when(mapper.toDTO(comment))
                .thenReturn(response);

        Page<CommentResponseDTO> result =
                service.getAllMemoryComments(userID, memoryID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(response);
        assertThat(result.getTotalElements()).isEqualTo(1);

        verify(repository).findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, FIRST_PAGE);
        verify(mapper).toDTO(comment);
        verifyNoInteractions(userRepository);
    }

    @Test
    void shouldReturnCommentsFromPrivateAccountsMemoryAsFollower() {
        authenticateUser(userID);

        anotherUser.setPrivacy(PrivacyTypes.PRIVATE);
        anotherUser.getFollowers().add(user);

        memory.setUser(anotherUser);

        Comment comment = createComment(
                commentID, anotherUser, memory, TEXT
        );

        CommentResponseDTO response =
                createCommentResponse(comment);

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(comment), FIRST_PAGE, 1));

        when(mapper.toDTO(comment))
                .thenReturn(response);

        Page<CommentResponseDTO> result =
                service.getAllMemoryComments(userID, memoryID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(response);
        assertThat(result.getTotalElements()).isEqualTo(1);

        verify(repository).findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, FIRST_PAGE);
        verify(mapper).toDTO(comment);
        verifyNoInteractions(userRepository);
    }

    @Test
    void shouldRejectListingCommentsFromAnotherUsersPrivateMemory() {
        authenticateUser(userID);

        memory.setUser(anotherUser);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.getAllMemoryComments(userID, memoryID, FIRST_PAGE)
        ).isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(
                repository, mapper, userRepository
        );
    }

    @Test
    void shouldRejectListingCommentsFromPrivateMemoryEvenAsFollower() {
        authenticateUser(userID);

        anotherUser.getFollowers().add(user);

        memory.setUser(anotherUser);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.getAllMemoryComments(userID, memoryID, FIRST_PAGE)
        ).isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(
                repository, mapper, userRepository
        );
    }

    @Test
    void shouldRejectListingCommentsFromPrivateAccountWithoutFollowing() {
        authenticateUser(userID);

        anotherUser.setPrivacy(PrivacyTypes.PRIVATE);

        memory.setUser(anotherUser);

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.getAllMemoryComments(userID, memoryID, FIRST_PAGE)
        ).isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(
                repository, mapper, userRepository
        );
    }

    @Test
    void shouldRejectListingCommentsFromNonexistentMemory() {
        authenticateUser(userID);

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.getAllMemoryComments(userID, memoryID, FIRST_PAGE)
        ).isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(
                repository, mapper, userRepository
        );
    }

    @Test
    void shouldRejectUnauthenticatedCommentListing() {
        assertThatThrownBy(() ->
                service.getAllMemoryComments(userID, memoryID, FIRST_PAGE)
        )
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(
                repository,
                mapper,
                memoryRepository,
                userRepository
        );
    }

    @Test
    void shouldRejectListingCommentsWithDifferentAuthenticatedUser() {
        authenticateUser(anotherUser.getUuid());

        assertThatThrownBy(() ->
                service.getAllMemoryComments(userID, memoryID, FIRST_PAGE)
        )
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(
                repository,
                mapper,
                memoryRepository,
                userRepository
        );
    }

    @Test
    void shouldReturnRequestedCommentPagePreservingPaginationMetadata() {
        authenticateUser(userID);

        PageRequest pageable = PageRequest.of(1, 10);

        Comment comment = createComment(
                commentID, anotherUser, memory, TEXT
        );

        CommentResponseDTO response = createCommentResponse(comment);

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, pageable))
                .thenReturn(new PageImpl<>(List.of(comment), pageable, 11));

        when(mapper.toDTO(comment))
                .thenReturn(response);

        Page<CommentResponseDTO> result =
                service.getAllMemoryComments(userID, memoryID, pageable);

        assertThat(result.getContent()).containsExactly(response);
        assertThat(result.getNumber()).isEqualTo(1);
        assertThat(result.getSize()).isEqualTo(10);
        assertThat(result.getTotalElements()).isEqualTo(11);
        assertThat(result.getTotalPages()).isEqualTo(2);
        assertThat(result.isLast()).isTrue();
        assertThat(result.hasNext()).isFalse();

        verify(memoryRepository).findById(memoryID);
        verify(repository).findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, pageable);
        verify(mapper).toDTO(comment);
        verifyNoInteractions(userRepository);
    }

    @Test
    void shouldReturnEmptyPageBeyondLastCommentPageWithoutLosingTotal() {
        authenticateUser(userID);

        PageRequest pageable = PageRequest.of(2, 10);

        when(memoryRepository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 11));

        Page<CommentResponseDTO> result =
                service.getAllMemoryComments(userID, memoryID, pageable);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getNumber()).isEqualTo(2);
        assertThat(result.getSize()).isEqualTo(10);
        assertThat(result.getTotalElements()).isEqualTo(11);
        assertThat(result.getTotalPages()).isEqualTo(2);
        assertThat(result.hasNext()).isFalse();

        verify(memoryRepository).findById(memoryID);
        verify(repository).findAllByMemory_UuidOrderByCreatedAtAscUuidAsc(memoryID, pageable);
        verifyNoInteractions(mapper, userRepository);
    }

    @Test
    void shouldDeleteOwnCommentSuccessfully() {
        Comment comment = prepareExistingComment();

        service.deleteComment(userID, commentID);

        verify(repository).findById(commentID);
        verify(repository).delete(comment);

        verifyNoInteractions(
                mapper, memoryRepository, userRepository
        );
    }

    @Test
    void shouldDeleteOwnCommentFromAnotherUsersPublicMemory() {
        memory.setUser(anotherUser);

        Comment comment = prepareExistingComment();

        service.deleteComment(userID, commentID);

        verify(repository).delete(comment);
    }

    @Test
    void shouldAllowMemoryOwnerToDeleteAnotherUsersComment() {
        authenticateUser(userID);

        Comment comment = createComment(
                commentID, anotherUser, memory, TEXT
        );

        when(repository.findById(commentID))
                .thenReturn(Optional.of(comment));

        service.deleteComment(userID, commentID);

        verify(repository).delete(comment);
    }

    @Test
    void shouldDeleteCommentFromOwnPrivateMemory() {
        memory.setVisibility(PrivacyTypes.PRIVATE);
        user.setPrivacy(PrivacyTypes.PRIVATE);

        Comment comment = prepareExistingComment();

        service.deleteComment(userID, commentID);

        verify(repository).delete(comment);
    }

    @Test
    void shouldAllowPrivateMemoryOwnerToDeleteAnotherUsersComment() {
        authenticateUser(userID);

        memory.setVisibility(PrivacyTypes.PRIVATE);

        Comment comment = createComment(
                commentID, anotherUser, memory, TEXT
        );

        when(repository.findById(commentID))
                .thenReturn(Optional.of(comment));

        service.deleteComment(userID, commentID);

        verify(repository).delete(comment);
    }

    @Test
    void shouldDeleteOwnCommentFromPrivateAccountsMemoryAsFollower() {
        anotherUser.setPrivacy(PrivacyTypes.PRIVATE);
        anotherUser.getFollowers().add(user);

        memory.setUser(anotherUser);

        Comment comment = prepareExistingComment();

        service.deleteComment(userID, commentID);

        verify(repository).delete(comment);
    }

    @Test
    void shouldRejectDeletingCommentWhenUserOwnsNeitherCommentNorMemory() {
        authenticateUser(userID);

        memory.setUser(anotherUser);

        User commentAuthor = createUser(
                UUID.randomUUID(), PrivacyTypes.PUBLIC
        );

        Comment comment = createComment(
                commentID, commentAuthor, memory, TEXT
        );

        when(repository.findById(commentID))
                .thenReturn(Optional.of(comment));

        assertThatThrownBy(() ->
                service.deleteComment(userID, commentID)
        )
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Você não pode excluir este comentário.");

        verify(repository, never()).delete(any(Comment.class));

        verifyNoInteractions(
                mapper, memoryRepository, userRepository
        );
    }

    @Test
    void shouldRejectDeletingOwnCommentWhenMemoryBecomesPrivate() {
        memory.setUser(anotherUser);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        prepareExistingComment();

        assertThatThrownBy(() ->
                service.deleteComment(userID, commentID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository, never()).delete(any(Comment.class));
    }

    @Test
    void shouldRejectDeletingOwnCommentAfterLosingAccessToPrivateAccount() {
        anotherUser.setPrivacy(PrivacyTypes.PRIVATE);

        memory.setUser(anotherUser);

        prepareExistingComment();

        assertThatThrownBy(() ->
                service.deleteComment(userID, commentID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository, never()).delete(any(Comment.class));
    }

    @Test
    void shouldRejectDeletingCommentFromPrivateMemoryEvenAsFollower() {
        anotherUser.getFollowers().add(user);

        memory.setUser(anotherUser);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        prepareExistingComment();

        assertThatThrownBy(() ->
                service.deleteComment(userID, commentID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository, never()).delete(any(Comment.class));
    }

    @Test
    void shouldRejectDeletingNonexistentComment() {
        authenticateUser(userID);

        when(repository.findById(commentID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.deleteComment(userID, commentID)
        ).isInstanceOf(CommentNotFoundException.class);

        verify(repository, never()).delete(any(Comment.class));

        verifyNoInteractions(
                mapper, memoryRepository, userRepository
        );
    }

    @Test
    void shouldRejectUnauthenticatedCommentDeletion() {
        assertThatThrownBy(() ->
                service.deleteComment(userID, commentID)
        )
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(
                repository,
                mapper,
                memoryRepository,
                userRepository
        );
    }

    @Test
    void shouldRejectDeletingCommentWithDifferentAuthenticatedUser() {
        authenticateUser(anotherUser.getUuid());

        assertThatThrownBy(() ->
                service.deleteComment(userID, commentID)
        )
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(
                repository,
                mapper,
                memoryRepository,
                userRepository
        );
    }
}
