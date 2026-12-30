package com.memoriumm.services;

import com.memoriumm.dtos.MemoryResponseDTO;
import com.memoriumm.dtos.UpdateMemoryDTO;
import com.memoriumm.dtos.UserMemoryResponse;
import com.memoriumm.entities.Memory;
import com.memoriumm.entities.Tag;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.enums.TagType;
import com.memoriumm.exception.*;
import com.memoriumm.mappers.MemoryMapper;
import com.memoriumm.repositories.MemoryRepository;
import com.memoriumm.repositories.TagRepository;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemoryServiceTest {

    @Mock
    private MemoryRepository repository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TagRepository tagRepository;

    @Mock
    private S3Service s3Service;

    @Mock
    private MemoryMapper mapper;

    @InjectMocks
    private MemoryService service;

    @Mock
    private FeedRankingService feedRankingService;

    private UUID userID;
    private UUID memoryID;
    private User user;
    private MockMultipartFile photo;

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 10);
    private static final PageRequest SECOND_PAGE = PageRequest.of(1, 10);

    private static final String TITLE = "Uma memória de outono";
    private static final String DESCRIPTION = "Um dia especial.";
    private static final String PHOTO_KEY = "memories/photo.jpg";

    @BeforeEach
    void setUp() {
        userID = UUID.randomUUID();
        memoryID = UUID.randomUUID();

        user = new User();
        user.setUuid(userID);
        user.setPrivacy(PrivacyTypes.PUBLIC);

        photo = new MockMultipartFile(
                "photo",
                "photo.jpg",
                "image/jpeg",
                new byte[]{1, 2, 3}
        );

        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private void authenticateUser(UUID id) {
        Jwt jwt = mock(Jwt.class);

        JwtAuthenticationToken authentication =
                mock(JwtAuthenticationToken.class);

        when(jwt.getSubject()).thenReturn(id.toString());
        when(authentication.getToken()).thenReturn(jwt);

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }

    private void prepareAuthenticatedUser() {
        authenticateUser(userID);

        when(userRepository.findById(userID))
                .thenReturn(Optional.of(user));
    }

    private MemoryResponseDTO createMemoryResponse() {
        return createMemoryResponse(false);
    }

    private MemoryResponseDTO createMemoryResponse(boolean favorited) {
        return new MemoryResponseDTO(
                memoryID,
                null,
                TITLE,
                "https://example.com/photo.jpg",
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

    private void prepareSuccessfulPublish(
            MemoryResponseDTO response
    ) {
        when(s3Service.uploadMemoryPicture(photo))
                .thenReturn(PHOTO_KEY);

        when(repository.save(any(Memory.class)))
                .thenAnswer(invocation -> {
                    Memory memory = invocation.getArgument(0);
                    memory.setUuid(memoryID);
                    return memory;
                });

        when(mapper.toDTO(any(Memory.class), eq(userID), eq(false)))
                .thenReturn(response);
    }

    private Tag createTag(
            int id,
            TagType visibility,
            User creator
    ) {
        Tag tag = new Tag();

        tag.setId(id);
        tag.setName("Tag " + id);
        tag.setVisibility(visibility);
        tag.setCreatedBy(creator);

        return tag;
    }

    private void completeTransaction(int status) {
        for (TransactionSynchronization synchronization :
                TransactionSynchronizationManager.getSynchronizations()) {

            synchronization.afterCompletion(status);
        }
    }

    private Memory createExistingMemory() {
        Memory memory = new Memory();

        memory.setUuid(memoryID);
        memory.setUser(user);
        memory.setTitle(TITLE);
        memory.setDescription(DESCRIPTION);
        memory.setPhoto(PHOTO_KEY);
        memory.setVisibility(PrivacyTypes.PUBLIC);

        return memory;
    }

    private UserMemoryResponse prepareSuccessfulUpdate(
            Memory memory,
            boolean favorited
    ) {
        UserMemoryResponse response = mock(UserMemoryResponse.class);

        when(repository.save(memory))
                .thenReturn(memory);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(favorited ? Set.of(memoryID) : Set.of());

        when(mapper.toDTOUserMemory(memory, userID, favorited))
                .thenReturn(response);

        return response;
    }

    private void commitTransaction() {
        for (TransactionSynchronization synchronization :
                TransactionSynchronizationManager.getSynchronizations()) {

            synchronization.afterCommit();
        }

        completeTransaction(TransactionSynchronization.STATUS_COMMITTED);
    }

    @Test
    void shouldPublishMemorySuccessfullyWithoutTags() {

        prepareAuthenticatedUser();

        MemoryResponseDTO expected = createMemoryResponse();

        prepareSuccessfulPublish(expected);

        MemoryResponseDTO result = service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                null
        );

        assertThat(result).isSameAs(expected);

        ArgumentCaptor<Memory> captor =
                ArgumentCaptor.forClass(Memory.class);

        verify(repository).save(captor.capture());

        Memory savedMemory = captor.getValue();

        assertThat(savedMemory.getUser()).isEqualTo(user);
        assertThat(savedMemory.getTitle()).isEqualTo(TITLE);
        assertThat(savedMemory.getPhoto()).isEqualTo(PHOTO_KEY);
        assertThat(savedMemory.getDescription())
                .isEqualTo(DESCRIPTION);
        assertThat(savedMemory.getVisibility())
                .isEqualTo(PrivacyTypes.PUBLIC);
        assertThat(savedMemory.getTags()).isEmpty();

        verify(s3Service).uploadMemoryPicture(photo);
        verify(mapper).toDTO(savedMemory, userID, false);
        verifyNoInteractions(tagRepository);
    }

    @Test
    void shouldPublishMemoryWithEmptyTagIds() {

        prepareAuthenticatedUser();

        MemoryResponseDTO expected = createMemoryResponse();

        prepareSuccessfulPublish(expected);

        MemoryResponseDTO result = service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                Set.of()
        );

        assertThat(result).isSameAs(expected);

        ArgumentCaptor<Memory> captor =
                ArgumentCaptor.forClass(Memory.class);

        verify(repository).save(captor.capture());

        assertThat(captor.getValue().getTags()).isEmpty();

        verifyNoInteractions(tagRepository);
    }

    @Test
    void shouldPublishMemoryWithAllowedTags() {

        prepareAuthenticatedUser();

        Tag defaultTag = createTag(
                1,
                TagType.DEFAULT,
                null
        );

        Tag communityTag = createTag(
                2,
                TagType.COMMUNITY,
                user
        );

        Tag privateTag = createTag(
                3,
                TagType.PRIVATE,
                user
        );

        Set<Integer> tagIds = Set.of(1, 2, 3);

        when(tagRepository.findAllById(tagIds))
                .thenReturn(List.of(
                        defaultTag,
                        communityTag,
                        privateTag
                ));

        MemoryResponseDTO expected = createMemoryResponse();

        prepareSuccessfulPublish(expected);

        MemoryResponseDTO result = service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                tagIds
        );

        assertThat(result).isSameAs(expected);

        ArgumentCaptor<Memory> captor =
                ArgumentCaptor.forClass(Memory.class);

        verify(repository).save(captor.capture());

        assertThat(captor.getValue().getTags())
                .containsExactlyInAnyOrder(
                        defaultTag,
                        communityTag,
                        privateTag
                );

        verify(tagRepository).findAllById(tagIds);
    }

    @Test
    void shouldThrowExceptionWhenUserDoesNotExist() {

        authenticateUser(userID);

        when(userRepository.findById(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                null
        )).isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(
                repository,
                s3Service,
                tagRepository,
                mapper
        );
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   "})
    void shouldThrowExceptionWhenTitleIsInvalid(String title) {

        prepareAuthenticatedUser();

        assertThatThrownBy(() -> service.publish(
                userID,
                title,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                null
        ))
                .isInstanceOf(InvalidTitleException.class)
                .hasMessage("Título inválido");

        verifyNoInteractions(repository, s3Service, mapper);
    }

    @Test
    void shouldThrowExceptionWhenTitleExceedsLimit() {

        prepareAuthenticatedUser();

        String invalidTitle = "a".repeat(101);

        assertThatThrownBy(() -> service.publish(
                userID,
                invalidTitle,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                null
        ))
                .isInstanceOf(InvalidTitleException.class)
                .hasMessage("Título inválido");

        verifyNoInteractions(repository, s3Service, mapper);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   "})
    void shouldThrowExceptionWhenDescriptionIsInvalid(
            String description
    ) {

        prepareAuthenticatedUser();

        assertThatThrownBy(() -> service.publish(
                userID,
                TITLE,
                photo,
                description,
                PrivacyTypes.PUBLIC,
                null
        ))
                .isInstanceOf(InvalidDescriptionException.class)
                .hasMessage("Descrição inválida");

        verifyNoInteractions(repository, s3Service, mapper);
    }

    @Test
    void shouldThrowExceptionWhenDescriptionExceedsLimit() {

        prepareAuthenticatedUser();

        String invalidDescription = "a".repeat(1001);

        assertThatThrownBy(() -> service.publish(
                userID,
                TITLE,
                photo,
                invalidDescription,
                PrivacyTypes.PUBLIC,
                null
        ))
                .isInstanceOf(InvalidDescriptionException.class)
                .hasMessage("Descrição inválida");

        verifyNoInteractions(repository, s3Service, mapper);
    }

    @Test
    void shouldThrowExceptionWhenVisibilityIsNull() {

        prepareAuthenticatedUser();

        assertThatThrownBy(() -> service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                null,
                null
        ))
                .isInstanceOf(InvalidVisibilityException.class)
                .hasMessage("Visibilidade obrigatória");

        verifyNoInteractions(repository, s3Service, mapper);
    }

    @Test
    void shouldThrowExceptionWhenTagsDoNotExist() {

        prepareAuthenticatedUser();

        Set<Integer> tagIds = Set.of(1, 2);

        Tag existingTag = createTag(
                1,
                TagType.DEFAULT,
                null
        );

        when(s3Service.uploadMemoryPicture(photo))
                .thenReturn(PHOTO_KEY);

        when(tagRepository.findAllById(tagIds))
                .thenReturn(List.of(existingTag));

        assertThatThrownBy(() -> service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                tagIds
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Uma ou mais tags não existem");

        verifyNoInteractions(repository, mapper);

        completeTransaction(
                TransactionSynchronization.STATUS_ROLLED_BACK
        );

        verify(s3Service).deletePicture(PHOTO_KEY);
    }

    @Test
    void shouldRejectPrivateTagFromAnotherUser() {

        prepareAuthenticatedUser();

        User anotherUser = new User();
        anotherUser.setUuid(UUID.randomUUID());

        Tag privateTag = createTag(
                1,
                TagType.PRIVATE,
                anotherUser
        );

        Set<Integer> tagIds = Set.of(1);

        when(s3Service.uploadMemoryPicture(photo))
                .thenReturn(PHOTO_KEY);

        when(tagRepository.findAllById(tagIds))
                .thenReturn(List.of(privateTag));

        assertThatThrownBy(() -> service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                tagIds
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Você não pode utilizar esta tag");

        verifyNoInteractions(repository, mapper);

        completeTransaction(
                TransactionSynchronization.STATUS_ROLLED_BACK
        );

        verify(s3Service).deletePicture(PHOTO_KEY);
    }

    @Test
    void shouldRejectPrivateTagWithoutCreator() {

        prepareAuthenticatedUser();

        Tag privateTag = createTag(
                1,
                TagType.PRIVATE,
                null
        );

        Set<Integer> tagIds = Set.of(1);

        when(s3Service.uploadMemoryPicture(photo))
                .thenReturn(PHOTO_KEY);

        when(tagRepository.findAllById(tagIds))
                .thenReturn(List.of(privateTag));

        assertThatThrownBy(() -> service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                tagIds
        )).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldPropagateExceptionWhenUploadFails() {

        prepareAuthenticatedUser();

        when(s3Service.uploadMemoryPicture(photo))
                .thenThrow(
                        new IllegalStateException("Erro ao enviar imagem")
                );

        assertThatThrownBy(() -> service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                null
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Erro ao enviar imagem");

        verifyNoInteractions(repository, tagRepository, mapper);

        assertThat(
                TransactionSynchronizationManager.getSynchronizations()
        ).isEmpty();
    }

    @Test
    void shouldDeleteUploadedPhotoWhenPersistenceFails() {

        prepareAuthenticatedUser();

        when(s3Service.uploadMemoryPicture(photo))
                .thenReturn(PHOTO_KEY);

        when(repository.save(any(Memory.class)))
                .thenThrow(
                        new IllegalStateException("Erro de persistência")
                );

        assertThatThrownBy(() -> service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                null
        )).isInstanceOf(IllegalStateException.class);

        completeTransaction(
                TransactionSynchronization.STATUS_ROLLED_BACK
        );

        verify(s3Service).deletePicture(PHOTO_KEY);
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldNotDeleteUploadedPhotoWhenTransactionCommits() {

        prepareAuthenticatedUser();

        prepareSuccessfulPublish(createMemoryResponse());

        service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                null
        );

        completeTransaction(
                TransactionSynchronization.STATUS_COMMITTED
        );

        verify(s3Service, never()).deletePicture(anyString());
    }

    @Test
    void shouldHandleExceptionWhenRollbackCleanupFails() {
        prepareAuthenticatedUser();

        prepareSuccessfulPublish(createMemoryResponse());

        doThrow(new IllegalStateException("Erro ao excluir imagem"))
                .when(s3Service)
                .deletePicture(PHOTO_KEY);

        service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                null
        );

        assertThatCode(() -> completeTransaction(
                TransactionSynchronization.STATUS_ROLLED_BACK
        )).doesNotThrowAnyException();

        verify(s3Service).deletePicture(PHOTO_KEY);
    }

    @Test
    void shouldRejectUnauthenticatedUser() {

        assertThatThrownBy(() -> service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                null
        )).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(
                userRepository,
                repository,
                s3Service,
                tagRepository,
                mapper
        );
    }

    @Test
    void shouldRejectAuthenticatedUserWithDifferentId() {

        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() -> service.publish(
                userID,
                TITLE,
                photo,
                DESCRIPTION,
                PrivacyTypes.PUBLIC,
                null
        )).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(
                userRepository,
                repository,
                s3Service,
                tagRepository,
                mapper
        );
    }

    @Test
    void shouldFindOwnMemoryByID() {
        authenticateUser(userID);

        Memory memory = new Memory();
        memory.setUuid(memoryID);
        memory.setUser(user);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        MemoryResponseDTO expected = createMemoryResponse(true);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(mapper.toDTO(memory, userID, true))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.findMemoryByID(memoryID, userID);

        assertThat(result).isSameAs(expected);
        assertThat(result.favorited()).isTrue();

        verify(repository).findById(memoryID);
        verify(userRepository).findFavoriteIds(userID);
        verify(mapper).toDTO(memory, userID, true);
    }

    @Test
    void shouldFindPublicMemoryFromPublicUser() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory memory = new Memory();
        memory.setUuid(memoryID);
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PUBLIC);

        MemoryResponseDTO expected = createMemoryResponse();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(memory, userID, false))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.findMemoryByID(memoryID, userID);

        assertThat(result).isSameAs(expected);

        verify(mapper).toDTO(memory, userID, false);
    }

    @Test
    void shouldFindPublicMemoryFromPrivateUserWhenFollowing() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PRIVATE);
        author.getFollowers().add(user);

        Memory memory = new Memory();
        memory.setUuid(memoryID);
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PUBLIC);

        MemoryResponseDTO expected = createMemoryResponse();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(memory, userID, false))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.findMemoryByID(memoryID, userID);

        assertThat(result).isSameAs(expected);

        verify(mapper).toDTO(memory, userID, false);
    }

    @Test
    void shouldRejectPublicMemoryFromPrivateUserWhenNotFollowing() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PRIVATE);

        Memory memory = new Memory();
        memory.setUuid(memoryID);
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PUBLIC);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.findMemoryByID(memoryID, userID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectPrivateMemoryFromAnotherUser() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory memory = new Memory();
        memory.setUuid(memoryID);
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.findMemoryByID(memoryID, userID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectPrivateMemoryEvenWhenFollowingAuthor() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PRIVATE);
        author.getFollowers().add(user);

        Memory memory = new Memory();
        memory.setUuid(memoryID);
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.findMemoryByID(memoryID, userID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldThrowExceptionWhenMemoryDoesNotExist() {
        authenticateUser(userID);

        when(repository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.findMemoryByID(memoryID, userID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository).findById(memoryID);
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenFindingMemory() {
        assertThatThrownBy(() ->
                service.findMemoryByID(memoryID, userID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldRejectDifferentViewerIdWhenFindingMemory() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.findMemoryByID(memoryID, userID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, mapper);
    }

    private void assertPageMetadata(
            Page<?> result,
            PageRequest pageable,
            long totalElements,
            int contentCount
    ) {
        assertThat(result.getNumber()).isEqualTo(pageable.getPageNumber());
        assertThat(result.getSize()).isEqualTo(pageable.getPageSize());
        assertThat(result.getNumberOfElements()).isEqualTo(contentCount);
        assertThat(result.getTotalElements()).isEqualTo(totalElements);
        assertThat(result.getTotalPages()).isEqualTo(
                (int) ((totalElements + pageable.getPageSize() - 1) / pageable.getPageSize())
        );
        assertThat(result.hasNext())
                .isEqualTo(pageable.getPageNumber() + 1 < result.getTotalPages());
    }

    @Test
    void shouldGetAllUserMemoriesSuccessfully() {
        authenticateUser(userID);

        UUID secondMemoryID = UUID.randomUUID();

        Memory firstMemory = new Memory();
        firstMemory.setUuid(memoryID);
        firstMemory.setUser(user);

        Memory secondMemory = new Memory();
        secondMemory.setUuid(secondMemoryID);
        secondMemory.setUser(user);

        UserMemoryResponse firstResponse = mock(UserMemoryResponse.class);
        UserMemoryResponse secondResponse = mock(UserMemoryResponse.class);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(repository.findAllByUser_UuidOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(firstMemory, secondMemory), FIRST_PAGE, 2));

        when(mapper.toDTOUserMemory(firstMemory, userID, true))
                .thenReturn(firstResponse);

        when(mapper.toDTOUserMemory(secondMemory, userID, false))
                .thenReturn(secondResponse);

        Page<UserMemoryResponse> result =
                service.getAllUserMemories(userID, FIRST_PAGE);

        assertThat(result.getContent())
                .containsExactly(firstResponse, secondResponse);
        assertPageMetadata(result, FIRST_PAGE, 2, 2);

        verify(userRepository).findFavoriteIds(userID);

        verify(repository)
                .findAllByUser_UuidOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE);

        verify(mapper).toDTOUserMemory(firstMemory, userID, true);
        verify(mapper).toDTOUserMemory(secondMemory, userID, false);
    }

    @Test
    void shouldGetAllUserMemoriesWithoutFavorites() {
        authenticateUser(userID);

        Memory memory = new Memory();
        memory.setUuid(memoryID);
        memory.setUser(user);

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(repository.findAllByUser_UuidOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(memory), FIRST_PAGE, 1));

        when(mapper.toDTOUserMemory(memory, userID, false))
                .thenReturn(expected);

        Page<UserMemoryResponse> result =
                service.getAllUserMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, FIRST_PAGE, 1, 1);

        verify(repository).findAllByUser_UuidOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE);

        verify(mapper).toDTOUserMemory(memory, userID, false);
    }

    @Test
    void shouldReturnEmptyPageWhenUserHasNoMemories() {
        authenticateUser(userID);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(repository.findAllByUser_UuidOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        Page<UserMemoryResponse> result =
                service.getAllUserMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertPageMetadata(result, FIRST_PAGE, 0, 0);

        verify(repository).findAllByUser_UuidOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingUserMemories() {
        assertThatThrownBy(() ->
                service.getAllUserMemories(userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(userRepository, repository, mapper);
    }

    @Test
    void shouldRejectDifferentUserIdWhenGettingUserMemories() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.getAllUserMemories(userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(userRepository, repository, mapper);
    }

    @Test
    void shouldGetAllProfileMemoriesFromPublicUser() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory firstMemory = new Memory();
        firstMemory.setUuid(memoryID);
        firstMemory.setUser(author);
        firstMemory.setVisibility(PrivacyTypes.PUBLIC);

        Memory secondMemory = new Memory();
        secondMemory.setUuid(UUID.randomUUID());
        secondMemory.setUser(author);
        secondMemory.setVisibility(PrivacyTypes.PUBLIC);

        MemoryResponseDTO firstResponse = mock(MemoryResponseDTO.class);
        MemoryResponseDTO secondResponse = mock(MemoryResponseDTO.class);

        when(userRepository.existsById(author.getUuid()))
                .thenReturn(true);

        when(repository.findVisibleProfileMemories(author.getUuid(), userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(firstMemory, secondMemory), FIRST_PAGE, 2));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(mapper.toDTO(firstMemory, userID, true))
                .thenReturn(firstResponse);

        when(mapper.toDTO(secondMemory, userID, false))
                .thenReturn(secondResponse);

        Page<MemoryResponseDTO> result =
                service.getAllUserProfileMemories(author.getUuid(), userID, FIRST_PAGE);

        assertThat(result.getContent())
                .containsExactly(firstResponse, secondResponse);
        assertPageMetadata(result, FIRST_PAGE, 2, 2);

        verify(repository).findVisibleProfileMemories(author.getUuid(), userID, PrivacyTypes.PUBLIC, FIRST_PAGE);

        verify(userRepository).findFavoriteIds(userID);
        verify(mapper).toDTO(firstMemory, userID, true);
        verify(mapper).toDTO(secondMemory, userID, false);
    }

    @Test
    void shouldGetOwnPublicAndPrivateProfileMemories() {
        authenticateUser(userID);

        Memory publicMemory = new Memory();
        publicMemory.setUuid(memoryID);
        publicMemory.setUser(user);
        publicMemory.setVisibility(PrivacyTypes.PUBLIC);

        Memory privateMemory = new Memory();
        privateMemory.setUuid(UUID.randomUUID());
        privateMemory.setUser(user);
        privateMemory.setVisibility(PrivacyTypes.PRIVATE);

        MemoryResponseDTO publicResponse = mock(MemoryResponseDTO.class);
        MemoryResponseDTO privateResponse = mock(MemoryResponseDTO.class);

        when(userRepository.existsById(userID))
                .thenReturn(true);

        when(repository.findVisibleProfileMemories(userID, userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(publicMemory, privateMemory), FIRST_PAGE, 2));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(publicMemory, userID, false))
                .thenReturn(publicResponse);

        when(mapper.toDTO(privateMemory, userID, false))
                .thenReturn(privateResponse);

        Page<MemoryResponseDTO> result =
                service.getAllUserProfileMemories(userID, userID, FIRST_PAGE);

        assertThat(result.getContent())
                .containsExactly(publicResponse, privateResponse);
        assertPageMetadata(result, FIRST_PAGE, 2, 2);

        verify(repository).findVisibleProfileMemories(userID, userID, PrivacyTypes.PUBLIC, FIRST_PAGE);
    }

    @Test
    void shouldMapOnlyVisibleMemoriesReturnedForPublicProfile() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory publicMemory = new Memory();
        publicMemory.setUuid(memoryID);
        publicMemory.setUser(author);
        publicMemory.setVisibility(PrivacyTypes.PUBLIC);

        Memory privateMemory = new Memory();
        privateMemory.setUuid(UUID.randomUUID());
        privateMemory.setUser(author);
        privateMemory.setVisibility(PrivacyTypes.PRIVATE);

        MemoryResponseDTO expected = mock(MemoryResponseDTO.class);

        when(userRepository.existsById(author.getUuid()))
                .thenReturn(true);

        when(repository.findVisibleProfileMemories(author.getUuid(), userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(publicMemory), FIRST_PAGE, 1));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(publicMemory, userID, false))
                .thenReturn(expected);

        Page<MemoryResponseDTO> result =
                service.getAllUserProfileMemories(author.getUuid(), userID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, FIRST_PAGE, 1, 1);

        verify(repository).findVisibleProfileMemories(author.getUuid(), userID, PrivacyTypes.PUBLIC, FIRST_PAGE);

        verify(mapper, never()).toDTO(eq(privateMemory), eq(userID), anyBoolean());
    }

    @Test
    void shouldGetPublicMemoriesFromPrivateProfileWhenFollowing() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PRIVATE);
        author.getFollowers().add(user);

        Memory publicMemory = new Memory();
        publicMemory.setUuid(memoryID);
        publicMemory.setUser(author);
        publicMemory.setVisibility(PrivacyTypes.PUBLIC);

        Memory privateMemory = new Memory();
        privateMemory.setUuid(UUID.randomUUID());
        privateMemory.setUser(author);
        privateMemory.setVisibility(PrivacyTypes.PRIVATE);

        MemoryResponseDTO expected = mock(MemoryResponseDTO.class);

        when(userRepository.existsById(author.getUuid()))
                .thenReturn(true);

        when(repository.findVisibleProfileMemories(author.getUuid(), userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(publicMemory), FIRST_PAGE, 1));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(publicMemory, userID, false))
                .thenReturn(expected);

        Page<MemoryResponseDTO> result =
                service.getAllUserProfileMemories(author.getUuid(), userID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, FIRST_PAGE, 1, 1);

        verify(repository).findVisibleProfileMemories(author.getUuid(), userID, PrivacyTypes.PUBLIC, FIRST_PAGE);

        verify(mapper, never()).toDTO(eq(privateMemory), eq(userID), anyBoolean());
    }

    @Test
    void shouldReturnEmptyPageFromPrivateProfileWhenNotFollowing() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PRIVATE);

        when(userRepository.existsById(author.getUuid()))
                .thenReturn(true);

        when(repository.findVisibleProfileMemories(author.getUuid(), userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        Page<MemoryResponseDTO> result =
                service.getAllUserProfileMemories(author.getUuid(), userID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertPageMetadata(result, FIRST_PAGE, 0, 0);

        verify(repository).findVisibleProfileMemories(author.getUuid(), userID, PrivacyTypes.PUBLIC, FIRST_PAGE);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldReturnEmptyPageWhenProfileHasNoMemories() {
        authenticateUser(userID);

        UUID authorID = UUID.randomUUID();

        when(userRepository.existsById(authorID))
                .thenReturn(true);

        when(repository.findVisibleProfileMemories(authorID, userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        Page<MemoryResponseDTO> result =
                service.getAllUserProfileMemories(authorID, userID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertPageMetadata(result, FIRST_PAGE, 0, 0);

        verify(repository).findVisibleProfileMemories(authorID, userID, PrivacyTypes.PUBLIC, FIRST_PAGE);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldThrowExceptionWhenProfileUserDoesNotExist() {
        authenticateUser(userID);

        UUID authorID = UUID.randomUUID();

        when(userRepository.existsById(authorID))
                .thenReturn(false);

        assertThatThrownBy(() ->
                service.getAllUserProfileMemories(authorID, userID, FIRST_PAGE)
        ).isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingProfileMemories() {
        UUID authorID = UUID.randomUUID();

        assertThatThrownBy(() ->
                service.getAllUserProfileMemories(authorID, userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(userRepository, repository, mapper);
    }

    @Test
    void shouldRejectDifferentViewerIdWhenGettingProfileMemories() {
        authenticateUser(UUID.randomUUID());

        UUID authorID = UUID.randomUUID();

        assertThatThrownBy(() ->
                service.getAllUserProfileMemories(authorID, userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(userRepository, repository, mapper);
    }

    @Test
    void shouldGetAllMemoriesSuccessfully() {
        authenticateUser(userID);

        Memory firstMemory = new Memory();
        firstMemory.setUuid(memoryID);

        Memory secondMemory = new Memory();
        secondMemory.setUuid(UUID.randomUUID());

        List<UUID> ranking = List.of(
                firstMemory.getUuid(),
                secondMemory.getUuid()
        );

        MemoryResponseDTO firstResponse = mock(MemoryResponseDTO.class);
        MemoryResponseDTO secondResponse = mock(MemoryResponseDTO.class);

        when(feedRankingService.getRanking(userID))
                .thenReturn(ranking);

        when(repository.findVisibleRankedMemories(
                ranking,
                userID,
                PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC
        )).thenReturn(List.of(firstMemory, secondMemory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(mapper.toDTO(firstMemory, userID, true))
                .thenReturn(firstResponse);

        when(mapper.toDTO(secondMemory, userID, false))
                .thenReturn(secondResponse);

        Page<MemoryResponseDTO> result =
                service.getAllMemories(userID, FIRST_PAGE);

        assertThat(result.getContent())
                .containsExactly(firstResponse, secondResponse);

        assertPageMetadata(result, FIRST_PAGE, 2, 2);

        verify(feedRankingService).getRanking(userID);

        verify(repository).findVisibleRankedMemories(
                ranking,
                userID,
                PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC
        );

        verify(userRepository).findFavoriteIds(userID);
        verify(mapper).toDTO(firstMemory, userID, true);
        verify(mapper).toDTO(secondMemory, userID, false);
    }

    @Test
    void shouldReturnEmptyPageWhenForYouFeedHasNoMemories() {
        authenticateUser(userID);

        when(feedRankingService.getRanking(userID))
                .thenReturn(List.of());

        Page<MemoryResponseDTO> result =
                service.getAllMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertPageMetadata(result, FIRST_PAGE, 0, 0);

        verify(feedRankingService).getRanking(userID);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldPreserveSecondForYouFeedPageMetadata() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        List<UUID> ranking = new java.util.ArrayList<>();

        for (int i = 0; i < 10; i++) {
            ranking.add(UUID.randomUUID());
        }

        ranking.add(memoryID);

        MemoryResponseDTO expected = mock(MemoryResponseDTO.class);

        when(feedRankingService.getRanking(userID))
                .thenReturn(ranking);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(repository.findVisibleRankedMemories(
                List.of(memoryID),
                userID,
                PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC
        )).thenReturn(List.of(memory));

        when(mapper.toDTO(memory, userID, true))
                .thenReturn(expected);

        Page<MemoryResponseDTO> result =
                service.getAllMemories(userID, SECOND_PAGE);

        assertThat(result.getContent()).containsExactly(expected);

        assertPageMetadata(result, SECOND_PAGE, 11, 1);

        verify(feedRankingService).getRanking(userID);

        verify(repository).findVisibleRankedMemories(
                List.of(memoryID),
                userID,
                PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC
        );

        verify(mapper).toDTO(memory, userID, true);
        verify(userRepository).findFavoriteIds(userID);
    }

    @Test
    void shouldRestoreOriginalForYouRankingOrder() {
        authenticateUser(userID);

        Memory firstMemory = new Memory();
        firstMemory.setUuid(memoryID);

        Memory secondMemory = new Memory();
        secondMemory.setUuid(UUID.randomUUID());

        List<UUID> ranking = List.of(
                firstMemory.getUuid(),
                secondMemory.getUuid()
        );

        MemoryResponseDTO firstResponse = mock(MemoryResponseDTO.class);
        MemoryResponseDTO secondResponse = mock(MemoryResponseDTO.class);

        when(feedRankingService.getRanking(userID))
                .thenReturn(ranking);

        when(repository.findVisibleRankedMemories(
                ranking,
                userID,
                PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC
        )).thenReturn(List.of(secondMemory, firstMemory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(firstMemory, userID, false))
                .thenReturn(firstResponse);

        when(mapper.toDTO(secondMemory, userID, false))
                .thenReturn(secondResponse);

        Page<MemoryResponseDTO> result =
                service.getAllMemories(userID, FIRST_PAGE);

        assertThat(result.getContent())
                .containsExactly(firstResponse, secondResponse);

        assertPageMetadata(result, FIRST_PAGE, 2, 2);
    }

    @Test
    void shouldExcludeMemoriesNoLongerVisibleInForYouRanking() {
        authenticateUser(userID);

        Memory visibleMemory = new Memory();
        visibleMemory.setUuid(memoryID);

        UUID inaccessibleMemoryID = UUID.randomUUID();

        List<UUID> ranking = List.of(
                inaccessibleMemoryID,
                memoryID
        );

        MemoryResponseDTO expected = mock(MemoryResponseDTO.class);

        when(feedRankingService.getRanking(userID))
                .thenReturn(ranking);

        when(repository.findVisibleRankedMemories(
                ranking,
                userID,
                PrivacyTypes.PUBLIC,
                PrivacyTypes.PUBLIC
        )).thenReturn(List.of(visibleMemory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(visibleMemory, userID, false))
                .thenReturn(expected);

        Page<MemoryResponseDTO> result =
                service.getAllMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(expected);

        assertThat(result.getNumberOfElements()).isEqualTo(1);

        verify(mapper).toDTO(visibleMemory, userID, false);
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void shouldReturnEmptyPageWhenOffsetExceedsForYouRanking() {
        authenticateUser(userID);

        when(feedRankingService.getRanking(userID))
                .thenReturn(List.of(memoryID));

        Page<MemoryResponseDTO> result =
                service.getAllMemories(userID, SECOND_PAGE);

        assertThat(result.getContent()).isEmpty();

        assertPageMetadata(result, SECOND_PAGE, 1, 0);

        verify(feedRankingService).getRanking(userID);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingForYouFeed() {
        assertThatThrownBy(() ->
                service.getAllMemories(userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldRejectDifferentViewerIdWhenGettingForYouFeed() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.getAllMemories(userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldGetAllFollowingMemoriesSuccessfully() {
        authenticateUser(userID);

        Memory firstMemory = new Memory();
        firstMemory.setUuid(memoryID);

        Memory secondMemory = new Memory();
        secondMemory.setUuid(UUID.randomUUID());

        MemoryResponseDTO firstResponse = mock(MemoryResponseDTO.class);
        MemoryResponseDTO secondResponse = mock(MemoryResponseDTO.class);

        when(repository
                .findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDescUuidDesc(
                        PrivacyTypes.PUBLIC,
                        userID,
                        FIRST_PAGE
                )).thenReturn(new PageImpl<>(List.of(firstMemory, secondMemory), FIRST_PAGE, 2));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(mapper.toDTO(firstMemory, userID, true))
                .thenReturn(firstResponse);

        when(mapper.toDTO(secondMemory, userID, false))
                .thenReturn(secondResponse);

        Page<MemoryResponseDTO> result =
                service.getAllFollowingMemories(userID, FIRST_PAGE);

        assertThat(result.getContent())
                .containsExactly(firstResponse, secondResponse);
        assertPageMetadata(result, FIRST_PAGE, 2, 2);

        verify(repository)
                .findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDescUuidDesc(
                        PrivacyTypes.PUBLIC,
                        userID,
                        FIRST_PAGE
                );

        verify(userRepository).findFavoriteIds(userID);
        verify(mapper).toDTO(firstMemory, userID, true);
        verify(mapper).toDTO(secondMemory, userID, false);
    }

    @Test
    void shouldReturnEmptyPageWhenFollowingFeedHasNoMemories() {
        authenticateUser(userID);

        when(repository
                .findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDescUuidDesc(
                        PrivacyTypes.PUBLIC,
                        userID,
                        FIRST_PAGE
                )).thenReturn(Page.empty(FIRST_PAGE));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        Page<MemoryResponseDTO> result =
                service.getAllFollowingMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertPageMetadata(result, FIRST_PAGE, 0, 0);

        verify(repository).findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDescUuidDesc(PrivacyTypes.PUBLIC, userID, FIRST_PAGE);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldPreserveSecondFollowingFeedPageMetadata() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        MemoryResponseDTO expected = mock(MemoryResponseDTO.class);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(repository.findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDescUuidDesc(PrivacyTypes.PUBLIC, userID, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(memory), SECOND_PAGE, 11));

        when(mapper.toDTO(memory, userID, false))
                .thenReturn(expected);

        Page<MemoryResponseDTO> result =
                service.getAllFollowingMemories(userID, SECOND_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, SECOND_PAGE, 11, 1);

        verify(repository).findAllByVisibilityAndUser_Followers_UuidOrderByCreatedAtDescUuidDesc(PrivacyTypes.PUBLIC, userID, SECOND_PAGE);
        verify(mapper).toDTO(memory, userID, false);
        verify(userRepository).findFavoriteIds(userID);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingFollowingFeed() {
        assertThatThrownBy(() ->
                service.getAllFollowingMemories(userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldRejectDifferentViewerIdWhenGettingFollowingFeed() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.getAllFollowingMemories(userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldPreserveSecondUserMemoriesPageMetadata() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(repository.findAllByUser_UuidOrderByCreatedAtDescUuidDesc(userID, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(memory), SECOND_PAGE, 11));

        when(mapper.toDTOUserMemory(memory, userID, true))
                .thenReturn(expected);

        Page<UserMemoryResponse> result =
                service.getAllUserMemories(userID, SECOND_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, SECOND_PAGE, 11, 1);

        verify(repository).findAllByUser_UuidOrderByCreatedAtDescUuidDesc(userID, SECOND_PAGE);
        verify(mapper).toDTOUserMemory(memory, userID, true);
        verify(userRepository).findFavoriteIds(userID);
    }

    @Test
    void shouldPreserveSecondProfileMemoriesPageMetadata() {
        authenticateUser(userID);

        UUID authorID = UUID.randomUUID();
        User author = new User();
        author.setUuid(authorID);
        author.setPrivacy(PrivacyTypes.PUBLIC);

        when(userRepository.existsById(authorID))
                .thenReturn(true);

        Memory memory = createExistingMemory();
        memory.setUser(author);

        MemoryResponseDTO expected = mock(MemoryResponseDTO.class);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(repository.findVisibleProfileMemories(authorID, userID, PrivacyTypes.PUBLIC, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(memory), SECOND_PAGE, 11));

        when(mapper.toDTO(memory, userID, false))
                .thenReturn(expected);

        Page<MemoryResponseDTO> result =
                service.getAllUserProfileMemories(authorID, userID, SECOND_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, SECOND_PAGE, 11, 1);

        verify(repository).findVisibleProfileMemories(authorID, userID, PrivacyTypes.PUBLIC, SECOND_PAGE);
        verify(mapper).toDTO(memory, userID, false);
        verify(userRepository).existsById(authorID);
        verify(userRepository).findFavoriteIds(userID);
    }

    @Test
    void shouldUpdateMemorySuccessfully() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                "Novo título",
                null,
                "Nova descrição",
                PrivacyTypes.PRIVATE,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        UserMemoryResponse expected =
                prepareSuccessfulUpdate(memory, false);

        UserMemoryResponse result =
                service.updateMemory(userID, memoryID, dto);

        assertThat(result).isSameAs(expected);
        assertThat(memory.getTitle()).isEqualTo("Novo título");
        assertThat(memory.getDescription()).isEqualTo("Nova descrição");
        assertThat(memory.getVisibility()).isEqualTo(PrivacyTypes.PRIVATE);
        assertThat(memory.getPhoto()).isEqualTo(PHOTO_KEY);

        verify(repository).save(memory);
        verify(mapper).toDTOUserMemory(memory, userID, false);
        verifyNoInteractions(s3Service, tagRepository);
    }

    @Test
    void shouldUpdateOnlyMemoryTitle() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                "Novo título",
                null,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        UserMemoryResponse expected =
                prepareSuccessfulUpdate(memory, false);

        UserMemoryResponse result =
                service.updateMemory(userID, memoryID, dto);

        assertThat(result).isSameAs(expected);
        assertThat(memory.getTitle()).isEqualTo("Novo título");
        assertThat(memory.getDescription()).isEqualTo(DESCRIPTION);
        assertThat(memory.getPhoto()).isEqualTo(PHOTO_KEY);
        assertThat(memory.getVisibility()).isEqualTo(PrivacyTypes.PUBLIC);

        verifyNoInteractions(s3Service, tagRepository);
    }

    @Test
    void shouldPreserveMemoryWhenAllFieldsAreNull() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        Tag existingTag = createTag(1, TagType.DEFAULT, null);
        memory.getTags().add(existingTag);

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                null,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        UserMemoryResponse expected =
                prepareSuccessfulUpdate(memory, false);

        UserMemoryResponse result =
                service.updateMemory(userID, memoryID, dto);

        assertThat(result).isSameAs(expected);
        assertThat(memory.getTitle()).isEqualTo(TITLE);
        assertThat(memory.getDescription()).isEqualTo(DESCRIPTION);
        assertThat(memory.getPhoto()).isEqualTo(PHOTO_KEY);
        assertThat(memory.getVisibility()).isEqualTo(PrivacyTypes.PUBLIC);
        assertThat(memory.getTags()).containsExactly(existingTag);

        verifyNoInteractions(s3Service, tagRepository);
    }

    @Test
    void shouldReturnFavoritedMemoryAfterUpdate() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                "Novo título",
                null,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        UserMemoryResponse expected =
                prepareSuccessfulUpdate(memory, true);

        UserMemoryResponse result =
                service.updateMemory(userID, memoryID, dto);

        assertThat(result).isSameAs(expected);

        verify(userRepository).findFavoriteIds(userID);
        verify(mapper).toDTOUserMemory(memory, userID, true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    void shouldRejectBlankTitleWhenUpdatingMemory(String title) {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                title,
                null,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        )
                .isInstanceOf(InvalidTitleException.class)
                .hasMessage("Título inválido");

        assertThat(memory.getTitle()).isEqualTo(TITLE);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(s3Service, mapper, userRepository);
    }

    @Test
    void shouldRejectTitleExceedingLimitWhenUpdatingMemory() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                "a".repeat(101),
                null,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        )
                .isInstanceOf(InvalidTitleException.class)
                .hasMessage("Título inválido");

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(s3Service, mapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    void shouldRejectBlankDescriptionWhenUpdatingMemory(
            String description
    ) {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                null,
                description,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        )
                .isInstanceOf(InvalidDescriptionException.class)
                .hasMessage("Descrição inválida");

        assertThat(memory.getDescription()).isEqualTo(DESCRIPTION);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(s3Service, mapper);
    }

    @Test
    void shouldRejectDescriptionExceedingLimitWhenUpdatingMemory() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                null,
                "a".repeat(1001),
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        )
                .isInstanceOf(InvalidDescriptionException.class)
                .hasMessage("Descrição inválida");

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(s3Service, mapper);
    }

    @Test
    void shouldUpdateMemoryPhotoAndDeleteOldPhotoAfterCommit() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        String newPhotoKey = "memories/new-photo.jpg";

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                photo,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(s3Service.uploadMemoryPicture(photo))
                .thenReturn(newPhotoKey);

        UserMemoryResponse expected =
                prepareSuccessfulUpdate(memory, false);

        UserMemoryResponse result =
                service.updateMemory(userID, memoryID, dto);

        assertThat(result).isSameAs(expected);
        assertThat(memory.getPhoto()).isEqualTo(newPhotoKey);

        verify(s3Service).uploadMemoryPicture(photo);
        verify(s3Service, never()).deletePicture(anyString());

        commitTransaction();

        verify(s3Service).deletePicture(PHOTO_KEY);
        verify(s3Service, never()).deletePicture(newPhotoKey);
    }

    @Test
    void shouldDeleteNewPhotoAndPreserveOldPhotoOnRollback() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        String newPhotoKey = "memories/new-photo.jpg";

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                photo,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(s3Service.uploadMemoryPicture(photo))
                .thenReturn(newPhotoKey);

        when(repository.save(memory))
                .thenThrow(new IllegalStateException("Erro de persistência"));

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        ).isInstanceOf(IllegalStateException.class);

        completeTransaction(
                TransactionSynchronization.STATUS_ROLLED_BACK
        );

        verify(s3Service).deletePicture(newPhotoKey);
        verify(s3Service, never()).deletePicture(PHOTO_KEY);

        verifyNoInteractions(mapper, userRepository);
    }

    @Test
    void shouldPreserveOldPhotoWhenNewUploadFails() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                photo,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(s3Service.uploadMemoryPicture(photo))
                .thenThrow(new IllegalStateException("Erro ao enviar imagem"));

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        )
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Erro ao enviar imagem");

        assertThat(memory.getPhoto()).isEqualTo(PHOTO_KEY);

        verify(s3Service, never()).deletePicture(anyString());
        verify(repository, never()).save(any(Memory.class));

        assertThat(
                TransactionSynchronizationManager.getSynchronizations()
        ).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void shouldSkipOldPhotoDeletionWhenKeyIsInvalid(String oldPhotoKey) {
        authenticateUser(userID);

        Memory memory = createExistingMemory();
        memory.setPhoto(oldPhotoKey);

        String newPhotoKey = "memories/new-photo.jpg";

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                photo,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(s3Service.uploadMemoryPicture(photo))
                .thenReturn(newPhotoKey);

        prepareSuccessfulUpdate(memory, false);

        service.updateMemory(userID, memoryID, dto);

        commitTransaction();

        assertThat(memory.getPhoto()).isEqualTo(newPhotoKey);

        verify(s3Service, never()).deletePicture(any());
    }

    @Test
    void shouldHandleExceptionWhenDeletingOldPhotoAfterCommit() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        String newPhotoKey = "memories/new-photo.jpg";

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                photo,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(s3Service.uploadMemoryPicture(photo))
                .thenReturn(newPhotoKey);

        prepareSuccessfulUpdate(memory, false);

        doThrow(new IllegalStateException("Erro ao excluir imagem"))
                .when(s3Service)
                .deletePicture(PHOTO_KEY);

        service.updateMemory(userID, memoryID, dto);

        assertThatCode(this::commitTransaction)
                .doesNotThrowAnyException();

        verify(s3Service).deletePicture(PHOTO_KEY);
        verify(s3Service, never()).deletePicture(newPhotoKey);
    }

    @Test
    void shouldReplaceExistingMemoryTags() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        Tag oldTag = createTag(1, TagType.DEFAULT, null);
        Tag newTag = createTag(2, TagType.COMMUNITY, user);
        Tag privateTag = createTag(3, TagType.PRIVATE, user);

        memory.getTags().add(oldTag);

        Set<Integer> tagIds = Set.of(2, 3);

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                null,
                null,
                null,
                tagIds
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(tagRepository.findAllById(tagIds))
                .thenReturn(List.of(newTag, privateTag));

        UserMemoryResponse expected =
                prepareSuccessfulUpdate(memory, false);

        UserMemoryResponse result =
                service.updateMemory(userID, memoryID, dto);

        assertThat(result).isSameAs(expected);

        assertThat(memory.getTags())
                .containsExactlyInAnyOrder(newTag, privateTag)
                .doesNotContain(oldTag);

        verify(repository).save(memory);
    }

    @Test
    void shouldRemoveAllMemoryTagsWhenTagIdsAreEmpty() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        memory.getTags().add(
                createTag(1, TagType.DEFAULT, null)
        );

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                null,
                null,
                null,
                Set.of()
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        prepareSuccessfulUpdate(memory, false);

        service.updateMemory(userID, memoryID, dto);

        assertThat(memory.getTags()).isEmpty();

        verify(repository).save(memory);
        verifyNoInteractions(tagRepository);
    }

    @Test
    void shouldRejectNonexistentTagsWhenUpdatingMemory() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        Tag existingTag = createTag(1, TagType.DEFAULT, null);
        memory.getTags().add(existingTag);

        Set<Integer> tagIds = Set.of(99);

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                null,
                null,
                null,
                tagIds
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(tagRepository.findAllById(tagIds))
                .thenReturn(List.of());

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        )
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Uma ou mais tags não existem");

        assertThat(memory.getTags()).containsExactly(existingTag);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectPrivateTagFromAnotherUserWhenUpdatingMemory() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        User anotherUser = new User();
        anotherUser.setUuid(UUID.randomUUID());

        Tag privateTag = createTag(
                1,
                TagType.PRIVATE,
                anotherUser
        );

        Set<Integer> tagIds = Set.of(1);

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                null,
                null,
                null,
                null,
                tagIds
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(tagRepository.findAllById(tagIds))
                .thenReturn(List.of(privateTag));

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        )
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Você não pode utilizar esta tag");

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldThrowExceptionWhenUpdatingNonexistentMemory() {
        authenticateUser(userID);

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                "Novo título",
                null,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository, never()).save(any(Memory.class));

        verifyNoInteractions(
                mapper,
                s3Service,
                tagRepository,
                userRepository
        );
    }

    @Test
    void shouldRejectUpdateFromAnotherMemoryOwner() {
        authenticateUser(userID);

        User anotherUser = new User();
        anotherUser.setUuid(UUID.randomUUID());

        Memory memory = createExistingMemory();
        memory.setUser(anotherUser);

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                "Novo título",
                null,
                null,
                null,
                null
        );

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        ).isInstanceOf(AccessDeniedException.class);

        assertThat(memory.getTitle()).isEqualTo(TITLE);

        verify(repository, never()).save(any(Memory.class));

        verifyNoInteractions(
                mapper,
                s3Service,
                tagRepository,
                userRepository
        );
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenUpdatingMemory() {
        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                "Novo título",
                null,
                null,
                null,
                null
        );

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(
                repository,
                mapper,
                s3Service,
                tagRepository,
                userRepository
        );
    }

    @Test
    void shouldRejectDifferentUserIdWhenUpdatingMemory() {
        authenticateUser(UUID.randomUUID());

        UpdateMemoryDTO dto = new UpdateMemoryDTO(
                "Novo título",
                null,
                null,
                null,
                null
        );

        assertThatThrownBy(() ->
                service.updateMemory(userID, memoryID, dto)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(
                repository,
                mapper,
                s3Service,
                tagRepository,
                userRepository
        );
    }

    @Test
    void shouldDeleteMemorySuccessfully() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        service.deleteMemory(userID, memoryID);

        verify(repository).delete(memory);
        verify(s3Service, never()).deletePicture(anyString());

        commitTransaction();

        verify(s3Service).deletePicture(PHOTO_KEY);
    }

    @Test
    void shouldPreserveMemoryPhotoWhenDeletionRollsBack() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        service.deleteMemory(userID, memoryID);

        completeTransaction(
                TransactionSynchronization.STATUS_ROLLED_BACK
        );

        verify(repository).delete(memory);
        verifyNoInteractions(s3Service);
    }

    @Test
    void shouldPreserveMemoryPhotoWhenRepositoryDeletionFails() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        doThrow(new IllegalStateException("Erro de persistência"))
                .when(repository)
                .delete(memory);

        assertThatThrownBy(() ->
                service.deleteMemory(userID, memoryID)
        ).isInstanceOf(IllegalStateException.class);

        assertThat(
                TransactionSynchronizationManager.getSynchronizations()
        ).isEmpty();

        verifyNoInteractions(s3Service);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void shouldDeleteMemoryWithoutPhoto(String photoKey) {
        authenticateUser(userID);

        Memory memory = createExistingMemory();
        memory.setPhoto(photoKey);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        service.deleteMemory(userID, memoryID);

        commitTransaction();

        verify(repository).delete(memory);
        verifyNoInteractions(s3Service);
    }

    @Test
    void shouldHandleExceptionWhenDeletingMemoryPhotoAfterCommit() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        doThrow(new IllegalStateException("Erro ao excluir imagem"))
                .when(s3Service)
                .deletePicture(PHOTO_KEY);

        service.deleteMemory(userID, memoryID);

        assertThatCode(this::commitTransaction)
                .doesNotThrowAnyException();

        verify(repository).delete(memory);
        verify(s3Service).deletePicture(PHOTO_KEY);
    }

    @Test
    void shouldThrowExceptionWhenDeletingNonexistentMemory() {
        authenticateUser(userID);

        when(repository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.deleteMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository, never()).delete(any(Memory.class));
        verifyNoInteractions(s3Service);
    }

    @Test
    void shouldRejectDeletionFromAnotherMemoryOwner() {
        authenticateUser(userID);

        User anotherUser = new User();
        anotherUser.setUuid(UUID.randomUUID());

        Memory memory = createExistingMemory();
        memory.setUser(anotherUser);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.deleteMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verify(repository, never()).delete(any(Memory.class));
        verifyNoInteractions(s3Service);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenDeletingMemory() {
        assertThatThrownBy(() ->
                service.deleteMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, s3Service);
    }

    @Test
    void shouldRejectDifferentUserIdWhenDeletingMemory() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.deleteMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, s3Service);
    }

    @Test
    void shouldLikeMemorySuccessfully() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();

        MemoryResponseDTO expected = createMemoryResponse(true);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.save(memory))
                .thenReturn(memory);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(mapper.toDTO(memory, userID, true))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.likeMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(result.favorited()).isTrue();
        assertThat(memory.getLikes()).containsExactly(user);

        verify(repository).save(memory);
        verify(userRepository).findFavoriteIds(userID);
        verify(mapper).toDTO(memory, userID, true);
    }

    @Test
    void shouldNotDuplicateLikeWhenMemoryIsAlreadyLiked() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();
        memory.getLikes().add(user);

        MemoryResponseDTO expected = createMemoryResponse();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.save(memory))
                .thenReturn(memory);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(memory, userID, false))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.likeMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(memory.getLikes()).containsExactly(user);

        verify(repository).save(memory);
    }

    @Test
    void shouldThrowExceptionWhenLikingNonexistentMemory() {
        authenticateUser(userID);

        when(repository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.likeMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldRejectLikeOnInaccessibleMemory() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory memory = createExistingMemory();
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.likeMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        assertThat(memory.getLikes()).isEmpty();

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldThrowExceptionWhenLikingUserDoesNotExist() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findById(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.likeMemory(userID, memoryID)
        ).isInstanceOf(UserNotFoundException.class);

        assertThat(memory.getLikes()).isEmpty();

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenLikingMemory() {
        assertThatThrownBy(() ->
                service.likeMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldRejectDifferentUserIdWhenLikingMemory() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.likeMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldUnlikeMemorySuccessfully() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();
        memory.getLikes().add(user);

        MemoryResponseDTO expected = createMemoryResponse(true);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.save(memory))
                .thenReturn(memory);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(mapper.toDTO(memory, userID, true))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.unlikeMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(result.favorited()).isTrue();
        assertThat(memory.getLikes()).isEmpty();

        verify(repository).save(memory);
        verify(userRepository).findFavoriteIds(userID);
        verify(mapper).toDTO(memory, userID, true);
    }

    @Test
    void shouldUnlikeMemoryWithoutExistingLike() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();

        MemoryResponseDTO expected = createMemoryResponse();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.save(memory))
                .thenReturn(memory);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(memory, userID, false))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.unlikeMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(memory.getLikes()).isEmpty();

        verify(repository).save(memory);
    }

    @Test
    void shouldPreserveOtherUsersLikesWhenUnlikingMemory() {
        prepareAuthenticatedUser();

        User anotherUser = new User();
        anotherUser.setUuid(UUID.randomUUID());

        Memory memory = createExistingMemory();
        memory.getLikes().add(user);
        memory.getLikes().add(anotherUser);

        MemoryResponseDTO expected = createMemoryResponse();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.save(memory))
                .thenReturn(memory);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(memory, userID, false))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.unlikeMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);

        assertThat(memory.getLikes())
                .containsExactly(anotherUser)
                .doesNotContain(user);

        verify(repository).save(memory);
    }

    @Test
    void shouldThrowExceptionWhenUnlikingNonexistentMemory() {
        authenticateUser(userID);

        when(repository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.unlikeMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldRejectUnlikeOnInaccessibleMemory() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory memory = createExistingMemory();
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PRIVATE);
        memory.getLikes().add(user);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.unlikeMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        assertThat(memory.getLikes()).containsExactly(user);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldThrowExceptionWhenUnlikingUserDoesNotExist() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();
        memory.getLikes().add(user);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findById(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.unlikeMemory(userID, memoryID)
        ).isInstanceOf(UserNotFoundException.class);

        assertThat(memory.getLikes()).containsExactly(user);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenUnlikingMemory() {
        assertThatThrownBy(() ->
                service.unlikeMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldRejectDifferentUserIdWhenUnlikingMemory() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.unlikeMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldAutumnHypeMemorySuccessfully() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();

        MemoryResponseDTO expected = createMemoryResponse(true);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.save(memory))
                .thenReturn(memory);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(mapper.toDTO(memory, userID, true))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.autumnHypeMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(result.favorited()).isTrue();
        assertThat(memory.getAutumnHypes()).containsExactly(user);
        assertThat(memory.getLikes()).isEmpty();

        verify(repository).save(memory);
        verify(userRepository).findFavoriteIds(userID);
        verify(mapper).toDTO(memory, userID, true);
    }

    @Test
    void shouldNotDuplicateAutumnHypeWhenMemoryIsAlreadyHyped() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();
        memory.getAutumnHypes().add(user);

        MemoryResponseDTO expected = createMemoryResponse();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.save(memory))
                .thenReturn(memory);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(memory, userID, false))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.autumnHypeMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(memory.getAutumnHypes()).containsExactly(user);

        verify(repository).save(memory);
    }

    @Test
    void shouldThrowExceptionWhenAutumnHypingNonexistentMemory() {
        authenticateUser(userID);

        when(repository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.autumnHypeMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldRejectAutumnHypeOnInaccessibleMemory() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory memory = createExistingMemory();
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.autumnHypeMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        assertThat(memory.getAutumnHypes()).isEmpty();

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldThrowExceptionWhenAutumnHypingUserDoesNotExist() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findById(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.autumnHypeMemory(userID, memoryID)
        ).isInstanceOf(UserNotFoundException.class);

        assertThat(memory.getAutumnHypes()).isEmpty();

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenAutumnHypingMemory() {
        assertThatThrownBy(() ->
                service.autumnHypeMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldRejectDifferentUserIdWhenAutumnHypingMemory() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.autumnHypeMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldUndoAutumnHypeSuccessfully() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();
        memory.getAutumnHypes().add(user);
        memory.getLikes().add(user);

        MemoryResponseDTO expected = createMemoryResponse(true);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.save(memory))
                .thenReturn(memory);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(mapper.toDTO(memory, userID, true))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.undoAutumnHypeMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(result.favorited()).isTrue();
        assertThat(memory.getAutumnHypes()).isEmpty();
        assertThat(memory.getLikes()).containsExactly(user);

        verify(repository).save(memory);
        verify(userRepository).findFavoriteIds(userID);
        verify(mapper).toDTO(memory, userID, true);
    }

    @Test
    void shouldUndoAutumnHypeWithoutExistingAutumnHype() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();

        MemoryResponseDTO expected = createMemoryResponse();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.save(memory))
                .thenReturn(memory);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(memory, userID, false))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.undoAutumnHypeMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(memory.getAutumnHypes()).isEmpty();

        verify(repository).save(memory);
    }

    @Test
    void shouldPreserveOtherUsersAutumnHypesWhenUndoingAutumnHype() {
        prepareAuthenticatedUser();

        User anotherUser = new User();
        anotherUser.setUuid(UUID.randomUUID());

        Memory memory = createExistingMemory();
        memory.getAutumnHypes().add(user);
        memory.getAutumnHypes().add(anotherUser);

        MemoryResponseDTO expected = createMemoryResponse();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(repository.save(memory))
                .thenReturn(memory);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(mapper.toDTO(memory, userID, false))
                .thenReturn(expected);

        MemoryResponseDTO result =
                service.undoAutumnHypeMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);

        assertThat(memory.getAutumnHypes())
                .containsExactly(anotherUser)
                .doesNotContain(user);

        verify(repository).save(memory);
    }

    @Test
    void shouldThrowExceptionWhenUndoingAutumnHypeOnNonexistentMemory() {
        authenticateUser(userID);

        when(repository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.undoAutumnHypeMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldRejectUndoAutumnHypeOnInaccessibleMemory() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory memory = createExistingMemory();
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PRIVATE);
        memory.getAutumnHypes().add(user);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.undoAutumnHypeMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        assertThat(memory.getAutumnHypes()).containsExactly(user);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldThrowExceptionWhenUndoingAutumnHypeAndUserDoesNotExist() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();
        memory.getAutumnHypes().add(user);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findById(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.undoAutumnHypeMemory(userID, memoryID)
        ).isInstanceOf(UserNotFoundException.class);

        assertThat(memory.getAutumnHypes()).containsExactly(user);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenUndoingAutumnHype() {
        assertThatThrownBy(() ->
                service.undoAutumnHypeMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldRejectDifferentUserIdWhenUndoingAutumnHype() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.undoAutumnHypeMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldFavoriteMemorySuccessfully() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(mapper.toDTOUserMemory(memory, userID, true))
                .thenReturn(expected);

        UserMemoryResponse result =
                service.favoriteMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(user.getFavorites()).containsExactly(memory);

        verify(userRepository).save(user);
        verify(mapper).toDTOUserMemory(memory, userID, true);
    }

    @Test
    void shouldNotDuplicateAlreadyFavoritedMemory() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();
        user.getFavorites().add(memory);

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(mapper.toDTOUserMemory(memory, userID, true))
                .thenReturn(expected);

        UserMemoryResponse result =
                service.favoriteMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(user.getFavorites()).containsExactly(memory);

        verify(userRepository).save(user);
    }

    @Test
    void shouldThrowExceptionWhenFavoritingNonexistentMemory() {
        authenticateUser(userID);

        when(repository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.favoriteMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldRejectFavoriteOnInaccessibleMemory() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory memory = createExistingMemory();
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.favoriteMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        assertThat(user.getFavorites()).isEmpty();

        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldThrowExceptionWhenFavoritingUserDoesNotExist() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findById(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.favoriteMemory(userID, memoryID)
        ).isInstanceOf(UserNotFoundException.class);

        verify(userRepository, never()).save(any(User.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenFavoritingMemory() {
        assertThatThrownBy(() ->
                service.favoriteMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldRejectDifferentUserIdWhenFavoritingMemory() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.favoriteMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldUnfavoriteMemorySuccessfully() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();
        user.getFavorites().add(memory);

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(mapper.toDTOUserMemory(memory, userID, false))
                .thenReturn(expected);

        UserMemoryResponse result =
                service.unfavoriteMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(user.getFavorites()).isEmpty();

        verify(mapper).toDTOUserMemory(memory, userID, false);
    }

    @Test
    void shouldUnfavoriteMemoryWithoutExistingFavorite() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(mapper.toDTOUserMemory(memory, userID, false))
                .thenReturn(expected);

        UserMemoryResponse result =
                service.unfavoriteMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(user.getFavorites()).isEmpty();

        verify(mapper).toDTOUserMemory(memory, userID, false);
    }

    @Test
    void shouldPreserveOtherFavoritesWhenUnfavoritingMemory() {
        prepareAuthenticatedUser();

        Memory memory = createExistingMemory();

        Memory anotherMemory = new Memory();
        anotherMemory.setUuid(UUID.randomUUID());

        user.getFavorites().add(memory);
        user.getFavorites().add(anotherMemory);

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(mapper.toDTOUserMemory(memory, userID, false))
                .thenReturn(expected);

        UserMemoryResponse result =
                service.unfavoriteMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);

        assertThat(user.getFavorites())
                .containsExactly(anotherMemory)
                .doesNotContain(memory);

        verify(mapper).toDTOUserMemory(memory, userID, false);
    }

    @Test
    void shouldThrowExceptionWhenUnfavoritingNonexistentMemory() {
        authenticateUser(userID);

        when(repository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.unfavoriteMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldRejectUnfavoriteOnInaccessibleMemory() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory memory = createExistingMemory();
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PRIVATE);

        user.getFavorites().add(memory);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.unfavoriteMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        assertThat(user.getFavorites()).containsExactly(memory);

        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldThrowExceptionWhenUnfavoritingUserDoesNotExist() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findById(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.unfavoriteMemory(userID, memoryID)
        ).isInstanceOf(UserNotFoundException.class);

        verify(userRepository, never()).save(any(User.class));
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenUnfavoritingMemory() {
        assertThatThrownBy(() ->
                service.unfavoriteMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldRejectDifferentUserIdWhenUnfavoritingMemory() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.unfavoriteMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldGetAllUserFavoriteMemoriesSuccessfully() {
        authenticateUser(userID);

        when(userRepository.existsById(userID))
                .thenReturn(true);

        Memory olderMemory = createExistingMemory();
        olderMemory.setCreatedAt(LocalDateTime.now().minusDays(2));

        Memory newerMemory = createExistingMemory();
        newerMemory.setUuid(UUID.randomUUID());
        newerMemory.setCreatedAt(LocalDateTime.now());

        user.getFavorites().add(olderMemory);
        user.getFavorites().add(newerMemory);

        UserMemoryResponse olderResponse = mock(UserMemoryResponse.class);
        UserMemoryResponse newerResponse = mock(UserMemoryResponse.class);

        when(mapper.toDTOUserMemory(olderMemory, userID, true))
                .thenReturn(olderResponse);

        when(mapper.toDTOUserMemory(newerMemory, userID, true))
                .thenReturn(newerResponse);

        when(repository.findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(newerMemory, olderMemory), FIRST_PAGE, 2));

        Page<UserMemoryResponse> result =
                service.getAllUserFavoriteMemories(userID, FIRST_PAGE);

        assertThat(result.getContent())
                .containsExactly(newerResponse, olderResponse);
        assertPageMetadata(result, FIRST_PAGE, 2, 2);

        verify(repository).findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE);

        verify(mapper).toDTOUserMemory(olderMemory, userID, true);
        verify(mapper).toDTOUserMemory(newerMemory, userID, true);
    }

    @Test
    void shouldReturnEmptyPageWhenUserHasNoFavoriteMemories() {
        authenticateUser(userID);

        when(userRepository.existsById(userID))
                .thenReturn(true);

        when(repository.findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        Page<UserMemoryResponse> result =
                service.getAllUserFavoriteMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertPageMetadata(result, FIRST_PAGE, 0, 0);

        verify(repository).findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldMapOnlyVisibleFavoritesReturnedByRepository() {
        authenticateUser(userID);

        when(userRepository.existsById(userID))
                .thenReturn(true);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory publicMemory = createExistingMemory();
        publicMemory.setUser(author);
        publicMemory.setCreatedAt(LocalDateTime.now().minusDays(1));

        Memory privateMemory = createExistingMemory();
        privateMemory.setUuid(UUID.randomUUID());
        privateMemory.setUser(author);
        privateMemory.setVisibility(PrivacyTypes.PRIVATE);
        privateMemory.setCreatedAt(LocalDateTime.now());

        user.getFavorites().add(publicMemory);
        user.getFavorites().add(privateMemory);

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(mapper.toDTOUserMemory(publicMemory, userID, true))
                .thenReturn(expected);

        when(repository.findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(publicMemory), FIRST_PAGE, 1));

        Page<UserMemoryResponse> result =
                service.getAllUserFavoriteMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, FIRST_PAGE, 1, 1);

        verify(repository).findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE);

        verify(mapper, never())
                .toDTOUserMemory(privateMemory, userID, true);

        assertThat(user.getFavorites())
                .containsExactlyInAnyOrder(publicMemory, privateMemory);
    }

    @Test
    void shouldIncludeOwnPrivateFavoriteMemory() {
        authenticateUser(userID);

        when(userRepository.existsById(userID))
                .thenReturn(true);

        Memory memory = createExistingMemory();
        memory.setVisibility(PrivacyTypes.PRIVATE);
        memory.setCreatedAt(LocalDateTime.now());

        user.getFavorites().add(memory);

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(mapper.toDTOUserMemory(memory, userID, true))
                .thenReturn(expected);

        when(repository.findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(memory), FIRST_PAGE, 1));

        Page<UserMemoryResponse> result =
                service.getAllUserFavoriteMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, FIRST_PAGE, 1, 1);

        verify(repository).findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE);
    }

    @Test
    void shouldIncludeFavoriteMemoryFromPrivateUserWhenFollowing() {
        authenticateUser(userID);

        when(userRepository.existsById(userID))
                .thenReturn(true);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PRIVATE);
        author.getFollowers().add(user);

        Memory memory = createExistingMemory();
        memory.setUser(author);
        memory.setCreatedAt(LocalDateTime.now());

        user.getFavorites().add(memory);

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(mapper.toDTOUserMemory(memory, userID, true))
                .thenReturn(expected);

        when(repository.findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(memory), FIRST_PAGE, 1));

        Page<UserMemoryResponse> result =
                service.getAllUserFavoriteMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, FIRST_PAGE, 1, 1);

        verify(repository).findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE);
    }

    @Test
    void shouldExcludeFavoriteMemoryFromPrivateUserWhenNotFollowing() {
        authenticateUser(userID);

        when(userRepository.existsById(userID))
                .thenReturn(true);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PRIVATE);

        Memory memory = createExistingMemory();
        memory.setUser(author);
        memory.setCreatedAt(LocalDateTime.now());

        user.getFavorites().add(memory);

        when(repository.findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        Page<UserMemoryResponse> result =
                service.getAllUserFavoriteMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertPageMetadata(result, FIRST_PAGE, 0, 0);

        verify(repository).findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE);

        verifyNoInteractions(mapper);

        assertThat(user.getFavorites()).containsExactly(memory);
    }

    @Test
    void shouldExcludePrivateFavoriteMemoryEvenWhenFollowingAuthor() {
        authenticateUser(userID);

        when(userRepository.existsById(userID))
                .thenReturn(true);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PRIVATE);
        author.getFollowers().add(user);

        Memory memory = createExistingMemory();
        memory.setUser(author);
        memory.setVisibility(PrivacyTypes.PRIVATE);
        memory.setCreatedAt(LocalDateTime.now());

        user.getFavorites().add(memory);

        when(repository.findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        Page<UserMemoryResponse> result =
                service.getAllUserFavoriteMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertPageMetadata(result, FIRST_PAGE, 0, 0);

        verify(repository).findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, FIRST_PAGE);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldThrowExceptionWhenFavoriteMemoriesUserDoesNotExist() {
        authenticateUser(userID);

        when(userRepository.existsById(userID))
                .thenReturn(false);

        assertThatThrownBy(() ->
                service.getAllUserFavoriteMemories(userID, FIRST_PAGE)
        ).isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(repository, mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingFavoriteMemories() {
        assertThatThrownBy(() ->
                service.getAllUserFavoriteMemories(userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(userRepository, repository, mapper);
    }

    @Test
    void shouldRejectDifferentUserIdWhenGettingFavoriteMemories() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.getAllUserFavoriteMemories(userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(userRepository, repository, mapper);
    }

    @Test
    void shouldPreserveSecondFavoriteMemoriesPageMetadata() {
        authenticateUser(userID);

        when(userRepository.existsById(userID))
                .thenReturn(true);

        Memory memory = createExistingMemory();

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(repository.findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(memory), SECOND_PAGE, 11));

        when(mapper.toDTOUserMemory(memory, userID, true))
                .thenReturn(expected);

        Page<UserMemoryResponse> result =
                service.getAllUserFavoriteMemories(userID, SECOND_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, SECOND_PAGE, 11, 1);

        verify(repository).findVisibleFavoriteMemories(userID, PrivacyTypes.PUBLIC, SECOND_PAGE);
        verify(mapper).toDTOUserMemory(memory, userID, true);
        verify(userRepository).existsById(userID);
        verifyNoMoreInteractions(userRepository);
    }

    @Test
    void shouldPinMemorySuccessfully() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();
        memory.setPinned(false);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(mapper.toDTOUserMemory(memory, userID, false))
                .thenReturn(expected);

        UserMemoryResponse result =
                service.pinMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(memory.isPinned()).isTrue();

        verify(repository).save(memory);
        verify(mapper).toDTOUserMemory(memory, userID, false);
    }

    @Test
    void shouldPinAlreadyPinnedMemory() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();
        memory.setPinned(true);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(mapper.toDTOUserMemory(memory, userID, false))
                .thenReturn(expected);

        UserMemoryResponse result =
                service.pinMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(memory.isPinned()).isTrue();

        verify(repository).save(memory);
    }

    @Test
    void shouldReturnFavoritedMemoryAfterPinning() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(mapper.toDTOUserMemory(memory, userID, true))
                .thenReturn(expected);

        UserMemoryResponse result =
                service.pinMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(memory.isPinned()).isTrue();

        verify(repository).save(memory);
        verify(mapper).toDTOUserMemory(memory, userID, true);
    }

    @Test
    void shouldThrowExceptionWhenPinningNonexistentMemory() {
        authenticateUser(userID);

        when(repository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.pinMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldRejectPinningMemoryFromAnotherOwner() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory memory = createExistingMemory();
        memory.setUser(author);
        memory.setPinned(false);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.pinMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        assertThat(memory.isPinned()).isFalse();

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenPinningMemory() {
        assertThatThrownBy(() ->
                service.pinMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldRejectDifferentUserIdWhenPinningMemory() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.pinMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldUnpinMemorySuccessfully() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();
        memory.setPinned(true);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(mapper.toDTOUserMemory(memory, userID, false))
                .thenReturn(expected);

        UserMemoryResponse result =
                service.unpinMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(memory.isPinned()).isFalse();

        verify(repository).save(memory);
        verify(mapper).toDTOUserMemory(memory, userID, false);
    }

    @Test
    void shouldUnpinAlreadyUnpinnedMemory() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();
        memory.setPinned(false);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(mapper.toDTOUserMemory(memory, userID, false))
                .thenReturn(expected);

        UserMemoryResponse result =
                service.unpinMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(memory.isPinned()).isFalse();

        verify(repository).save(memory);
    }

    @Test
    void shouldReturnFavoritedMemoryAfterUnpinning() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();
        memory.setPinned(true);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(mapper.toDTOUserMemory(memory, userID, true))
                .thenReturn(expected);

        UserMemoryResponse result =
                service.unpinMemory(userID, memoryID);

        assertThat(result).isSameAs(expected);
        assertThat(memory.isPinned()).isFalse();

        verify(repository).save(memory);
        verify(mapper).toDTOUserMemory(memory, userID, true);
    }

    @Test
    void shouldThrowExceptionWhenUnpinningNonexistentMemory() {
        authenticateUser(userID);

        when(repository.findById(memoryID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.unpinMemory(userID, memoryID)
        ).isInstanceOf(MemoryNotFoundException.class);

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldRejectUnpinningMemoryFromAnotherOwner() {
        authenticateUser(userID);

        User author = new User();
        author.setUuid(UUID.randomUUID());
        author.setPrivacy(PrivacyTypes.PUBLIC);

        Memory memory = createExistingMemory();
        memory.setUser(author);
        memory.setPinned(true);

        when(repository.findById(memoryID))
                .thenReturn(Optional.of(memory));

        assertThatThrownBy(() ->
                service.unpinMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        assertThat(memory.isPinned()).isTrue();

        verify(repository, never()).save(any(Memory.class));
        verifyNoInteractions(userRepository, mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenUnpinningMemory() {
        assertThatThrownBy(() ->
                service.unpinMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldRejectDifferentUserIdWhenUnpinningMemory() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.unpinMemory(userID, memoryID)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, userRepository, mapper);
    }

    @Test
    void shouldGetAllUserPinnedMemoriesSuccessfully() {
        authenticateUser(userID);

        Memory firstMemory = createExistingMemory();
        firstMemory.setPinned(true);

        Memory secondMemory = createExistingMemory();
        secondMemory.setUuid(UUID.randomUUID());
        secondMemory.setPinned(true);

        UserMemoryResponse firstResponse = mock(UserMemoryResponse.class);
        UserMemoryResponse secondResponse = mock(UserMemoryResponse.class);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of(memoryID));

        when(repository
                .findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(firstMemory, secondMemory), FIRST_PAGE, 2));

        when(mapper.toDTOUserMemory(firstMemory, userID, true))
                .thenReturn(firstResponse);

        when(mapper.toDTOUserMemory(secondMemory, userID, false))
                .thenReturn(secondResponse);

        Page<UserMemoryResponse> result =
                service.getAllUserPinnedMemories(userID, FIRST_PAGE);

        assertThat(result.getContent())
                .containsExactly(firstResponse, secondResponse);
        assertPageMetadata(result, FIRST_PAGE, 2, 2);

        verify(userRepository).findFavoriteIds(userID);

        verify(repository)
                .findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE);

        verify(mapper).toDTOUserMemory(firstMemory, userID, true);
        verify(mapper).toDTOUserMemory(secondMemory, userID, false);
    }

    @Test
    void shouldGetAllUserPinnedMemoriesWithoutFavorites() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();
        memory.setPinned(true);

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(repository
                .findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(memory), FIRST_PAGE, 1));

        when(mapper.toDTOUserMemory(memory, userID, false))
                .thenReturn(expected);

        Page<UserMemoryResponse> result =
                service.getAllUserPinnedMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, FIRST_PAGE, 1, 1);

        verify(repository).findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE);

        verify(mapper).toDTOUserMemory(memory, userID, false);
    }

    @Test
    void shouldReturnEmptyPageWhenUserHasNoPinnedMemories() {
        authenticateUser(userID);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(repository
                .findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        Page<UserMemoryResponse> result =
                service.getAllUserPinnedMemories(userID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertPageMetadata(result, FIRST_PAGE, 0, 0);

        verify(repository).findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(userID, FIRST_PAGE);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUserWhenGettingPinnedMemories() {
        assertThatThrownBy(() ->
                service.getAllUserPinnedMemories(userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(userRepository, repository, mapper);
    }

    @Test
    void shouldRejectDifferentUserIdWhenGettingPinnedMemories() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.getAllUserPinnedMemories(userID, FIRST_PAGE)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(userRepository, repository, mapper);
    }

    @Test
    void shouldPreserveSecondPinnedMemoriesPageMetadata() {
        authenticateUser(userID);

        Memory memory = createExistingMemory();
        memory.setPinned(true);

        UserMemoryResponse expected = mock(UserMemoryResponse.class);

        when(userRepository.findFavoriteIds(userID))
                .thenReturn(Set.of());

        when(repository.findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(userID, SECOND_PAGE))
                .thenReturn(new PageImpl<>(List.of(memory), SECOND_PAGE, 11));

        when(mapper.toDTOUserMemory(memory, userID, false))
                .thenReturn(expected);

        Page<UserMemoryResponse> result =
                service.getAllUserPinnedMemories(userID, SECOND_PAGE);

        assertThat(result.getContent()).containsExactly(expected);
        assertPageMetadata(result, SECOND_PAGE, 11, 1);

        verify(repository).findAllByUser_UuidAndPinnedTrueOrderByCreatedAtDescUuidDesc(userID, SECOND_PAGE);
        verify(mapper).toDTOUserMemory(memory, userID, false);
        verify(userRepository).findFavoriteIds(userID);
    }
}
