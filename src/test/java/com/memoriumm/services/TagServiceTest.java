package com.memoriumm.services;

import com.memoriumm.dtos.TagResponseDTO;
import com.memoriumm.dtos.UpdateTagDTO;
import com.memoriumm.entities.Tag;
import com.memoriumm.entities.User;
import com.memoriumm.enums.TagType;
import com.memoriumm.exception.TagAlreadyExistsException;
import com.memoriumm.exception.TagNotFoundException;
import com.memoriumm.exception.UserNotFoundException;
import com.memoriumm.mappers.TagMapper;
import com.memoriumm.repositories.TagRepository;
import com.memoriumm.repositories.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TagServiceTest {

    @Mock
    private TagRepository repository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TagMapper mapper;

    @Mock
    private QueryCacheService queryCacheService;

    @InjectMocks
    private TagService service;

    private UUID userID;
    private User user;

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 20);
    private static final Duration DEFAULT_TAGS_CACHE_TTL = Duration.ofHours(24);
    private static final Duration COMMUNITY_TAGS_CACHE_TTL = Duration.ofMinutes(5);
    private static final String COMMUNITY_CACHE = "community-tags";
    private static final String COMMUNITY_VERSION_KEY = COMMUNITY_CACHE + ":version";

    private static final int TAG_ID = 1;
    private static final String NAME = "Outono";
    private static final String ICON = "leaf";

    @BeforeEach
    void setUp() {
        userID = UUID.randomUUID();

        user = new User();
        user.setUuid(userID);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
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

    private void prepareAuthenticatedUser() {
        authenticateUser(userID);

        when(userRepository.findById(userID))
                .thenReturn(Optional.of(user));
    }

    private Tag createTag(
            int id,
            String name,
            String icon,
            TagType visibility,
            User owner
    ) {
        Tag tag = new Tag();
        tag.setId(id);
        tag.setName(name);
        tag.setIcon(icon);
        tag.setVisibility(visibility);
        tag.setCreatedBy(owner);

        return tag;
    }

    private TagResponseDTO createTagResponse(Tag tag) {
        return new TagResponseDTO(
                tag.getId(),
                tag.getName(),
                tag.getIcon(),
                tag.getVisibility()
        );
    }

    private void mockTagCache(Duration ttl) {
        Map<String, Object> cachedValues = new HashMap<>();

        when(queryCacheService.getOrLoad(
                anyString(), any(), eq(ttl), any()
        )).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            Supplier<?> loader = invocation.getArgument(3);
            return cachedValues.computeIfAbsent(key, ignored -> loader.get());
        });
    }

    private void mockDefaultTagsCache() {
        ReflectionTestUtils.setField(
                service, "defaultTagsCacheTtl", DEFAULT_TAGS_CACHE_TTL
        );

        mockTagCache(DEFAULT_TAGS_CACHE_TTL);
    }

    private void mockCommunityTagsCache(String... versions) {
        ReflectionTestUtils.setField(
                service, "communityTagsCacheTtl", COMMUNITY_TAGS_CACHE_TTL
        );

        mockTagCache(COMMUNITY_TAGS_CACHE_TTL);

        if (versions.length == 0) {
            when(queryCacheService.getVersion(
                    COMMUNITY_CACHE, COMMUNITY_TAGS_CACHE_TTL
            )).thenReturn("version-1");
        } else {
            when(queryCacheService.getVersion(
                    COMMUNITY_CACHE, COMMUNITY_TAGS_CACHE_TTL
            )).thenReturn(versions[0], Arrays.copyOfRange(versions, 1, versions.length));
        }
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldRegisterTagSuccessfully(TagType visibility) {
        prepareAuthenticatedUser();

        Tag savedTag = createTag(
                TAG_ID, NAME, ICON, visibility, user
        );

        TagResponseDTO expected = createTagResponse(savedTag);

        when(repository.save(any(Tag.class)))
                .thenReturn(savedTag);

        when(mapper.toDTO(savedTag))
                .thenReturn(expected);

        TagResponseDTO result = service.register(
                userID, NAME, ICON, visibility
        );

        assertThat(result).isEqualTo(expected);

        ArgumentCaptor<Tag> captor =
                ArgumentCaptor.forClass(Tag.class);

        verify(repository).save(captor.capture());

        Tag capturedTag = captor.getValue();

        assertThat(capturedTag.getName()).isEqualTo(NAME);
        assertThat(capturedTag.getIcon()).isEqualTo(ICON);
        assertThat(capturedTag.getVisibility()).isEqualTo(visibility);
        assertThat(capturedTag.getCreatedBy()).isEqualTo(user);

        verify(repository)
                .existsByCreatedBy_UuidAndName(userID, NAME);

        verify(mapper).toDTO(savedTag);

        if (visibility == TagType.COMMUNITY) {
            verify(queryCacheService).invalidateAfterCommit(COMMUNITY_VERSION_KEY);
        } else {
            verifyNoInteractions(queryCacheService);
        }
    }

    @Test
    void shouldRegisterTagWithoutIcon() {
        prepareAuthenticatedUser();

        Tag savedTag = createTag(
                TAG_ID, NAME, null, TagType.PRIVATE, user
        );

        TagResponseDTO expected = createTagResponse(savedTag);

        when(repository.save(any(Tag.class)))
                .thenReturn(savedTag);

        when(mapper.toDTO(savedTag))
                .thenReturn(expected);

        TagResponseDTO result = service.register(
                userID, NAME, null, TagType.PRIVATE
        );

        assertThat(result).isEqualTo(expected);
        assertThat(result.icon()).isNull();

        ArgumentCaptor<Tag> captor =
                ArgumentCaptor.forClass(Tag.class);

        verify(repository).save(captor.capture());

        assertThat(captor.getValue().getIcon()).isNull();

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRegisterTagWithMaximumAllowedFieldLengths() {
        prepareAuthenticatedUser();

        String name = "a".repeat(50);
        String icon = "b".repeat(50);

        Tag savedTag = createTag(
                TAG_ID, name, icon, TagType.COMMUNITY, user
        );

        TagResponseDTO expected = createTagResponse(savedTag);

        when(repository.save(any(Tag.class)))
                .thenReturn(savedTag);

        when(mapper.toDTO(savedTag))
                .thenReturn(expected);

        TagResponseDTO result = service.register(
                userID, name, icon, TagType.COMMUNITY
        );

        assertThat(result).isEqualTo(expected);

        ArgumentCaptor<Tag> captor =
                ArgumentCaptor.forClass(Tag.class);

        verify(repository).save(captor.capture());

        assertThat(captor.getValue().getName()).hasSize(50);
        assertThat(captor.getValue().getIcon()).hasSize(50);

        verify(queryCacheService).invalidateAfterCommit(COMMUNITY_VERSION_KEY);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "\t", "\n"})
    void shouldRejectRegisteringTagWithInvalidName(String name) {
        prepareAuthenticatedUser();

        assertThatThrownBy(() -> service.register(
                userID, name, ICON, TagType.PRIVATE
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Nome da tag inválido");

        verifyNoInteractions(repository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectRegisteringTagWithNameExceedingLimit() {
        prepareAuthenticatedUser();

        String name = "a".repeat(51);

        assertThatThrownBy(() -> service.register(
                userID, name, ICON, TagType.PRIVATE
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Nome da tag inválido");

        verifyNoInteractions(repository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectRegisteringTagWithIconExceedingLimit() {
        prepareAuthenticatedUser();

        String icon = "a".repeat(51);

        assertThatThrownBy(() -> service.register(
                userID, NAME, icon, TagType.PRIVATE
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Ícone inválido");

        verifyNoInteractions(repository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectRegisteringTagWithNullVisibility() {
        prepareAuthenticatedUser();

        assertThatThrownBy(() -> service.register(
                userID, NAME, ICON, null
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Visibilidade inválida");

        verifyNoInteractions(repository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectRegisteringDefaultTag() {
        prepareAuthenticatedUser();

        assertThatThrownBy(() -> service.register(
                userID, NAME, ICON, TagType.DEFAULT
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Visibilidade inválida");

        verifyNoInteractions(repository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectRegisteringDuplicateTag() {
        prepareAuthenticatedUser();

        when(repository.existsByCreatedBy_UuidAndName(
                userID, NAME
        )).thenReturn(true);

        assertThatThrownBy(() -> service.register(
                userID, NAME, ICON, TagType.PRIVATE
        ))
                .isInstanceOf(TagAlreadyExistsException.class);

        verify(repository, never()).save(any(Tag.class));
        verifyNoInteractions(mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectRegisteringTagForNonexistentUser() {
        authenticateUser(userID);

        when(userRepository.findById(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.register(
                userID, NAME, ICON, TagType.PRIVATE
        ))
                .isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(repository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectUnauthenticatedTagRegistration() {
        assertThatThrownBy(() -> service.register(
                userID, NAME, ICON, TagType.PRIVATE
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectRegisteringTagForAnotherUser() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() -> service.register(
                userID, NAME, ICON, TagType.PRIVATE
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    private Tag prepareExistingTag() {
        authenticateUser(userID);

        Tag tag = createTag(
                TAG_ID, NAME, ICON, TagType.PRIVATE, user
        );

        when(repository.findById(TAG_ID))
                .thenReturn(Optional.of(tag));

        return tag;
    }

    @Test
    void shouldUpdateAllTagFieldsSuccessfully() {
        Tag tag = prepareExistingTag();

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", "snowflake", TagType.COMMUNITY
        );

        TagResponseDTO expected = new TagResponseDTO(
                TAG_ID, "Inverno", "snowflake", TagType.COMMUNITY
        );

        when(repository.save(tag)).thenReturn(tag);
        when(mapper.toDTO(tag)).thenReturn(expected);

        TagResponseDTO result = service.updateTag(
                userID, TAG_ID, dto
        );

        assertThat(result).isEqualTo(expected);

        assertThat(tag.getName()).isEqualTo("Inverno");
        assertThat(tag.getIcon()).isEqualTo("snowflake");
        assertThat(tag.getVisibility()).isEqualTo(TagType.COMMUNITY);
        assertThat(tag.getCreatedBy()).isEqualTo(user);

        verify(repository)
                .existsByCreatedBy_UuidAndName(userID, "Inverno");

        verify(repository).save(tag);
        verify(mapper).toDTO(tag);

        verify(queryCacheService).invalidateAfterCommit(COMMUNITY_VERSION_KEY);
    }

    @Test
    void shouldUpdateOnlyTagName() {
        Tag tag = prepareExistingTag();

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        when(repository.save(tag)).thenReturn(tag);
        when(mapper.toDTO(tag))
                .thenAnswer(invocation -> createTagResponse(tag));

        TagResponseDTO result = service.updateTag(
                userID, TAG_ID, dto
        );

        assertThat(result.name()).isEqualTo("Inverno");
        assertThat(result.icon()).isEqualTo(ICON);
        assertThat(result.visibility()).isEqualTo(TagType.PRIVATE);

        assertThat(tag.getName()).isEqualTo("Inverno");
        assertThat(tag.getIcon()).isEqualTo(ICON);
        assertThat(tag.getVisibility()).isEqualTo(TagType.PRIVATE);

        verify(repository).save(tag);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldUpdateOnlyTagIcon() {
        Tag tag = prepareExistingTag();

        UpdateTagDTO dto = new UpdateTagDTO(
                null, "heart", null
        );

        when(repository.save(tag)).thenReturn(tag);
        when(mapper.toDTO(tag))
                .thenAnswer(invocation -> createTagResponse(tag));

        TagResponseDTO result = service.updateTag(
                userID, TAG_ID, dto
        );

        assertThat(result.name()).isEqualTo(NAME);
        assertThat(result.icon()).isEqualTo("heart");
        assertThat(result.visibility()).isEqualTo(TagType.PRIVATE);

        assertThat(tag.getIcon()).isEqualTo("heart");

        verify(repository, never())
                .existsByCreatedBy_UuidAndName(any(), anyString());

        verify(repository).save(tag);

        verifyNoInteractions(queryCacheService);
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldUpdateOnlyTagVisibility(TagType visibility) {
        Tag tag = prepareExistingTag();

        tag.setVisibility(
                visibility == TagType.PRIVATE
                        ? TagType.COMMUNITY
                        : TagType.PRIVATE
        );

        UpdateTagDTO dto = new UpdateTagDTO(
                null, null, visibility
        );

        when(repository.save(tag)).thenReturn(tag);
        when(mapper.toDTO(tag))
                .thenAnswer(invocation -> createTagResponse(tag));

        TagResponseDTO result = service.updateTag(
                userID, TAG_ID, dto
        );

        assertThat(result.name()).isEqualTo(NAME);
        assertThat(result.icon()).isEqualTo(ICON);
        assertThat(result.visibility()).isEqualTo(visibility);

        assertThat(tag.getVisibility()).isEqualTo(visibility);

        verify(repository).save(tag);

        verify(queryCacheService).invalidateAfterCommit(COMMUNITY_VERSION_KEY);
    }

    @Test
    void shouldPreserveTagWhenAllUpdateFieldsAreNull() {
        Tag tag = prepareExistingTag();

        UpdateTagDTO dto = new UpdateTagDTO(
                null, null, null
        );

        TagResponseDTO expected = createTagResponse(tag);

        when(repository.save(tag)).thenReturn(tag);
        when(mapper.toDTO(tag)).thenReturn(expected);

        TagResponseDTO result = service.updateTag(
                userID, TAG_ID, dto
        );

        assertThat(result).isEqualTo(expected);

        assertThat(tag.getName()).isEqualTo(NAME);
        assertThat(tag.getIcon()).isEqualTo(ICON);
        assertThat(tag.getVisibility()).isEqualTo(TagType.PRIVATE);

        verify(repository, never())
                .existsByCreatedBy_UuidAndName(any(), anyString());

        verify(repository).save(tag);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldSkipDuplicateValidationWhenNameIsUnchanged() {
        Tag tag = prepareExistingTag();

        UpdateTagDTO dto = new UpdateTagDTO(
                NAME, null, null
        );

        when(repository.save(tag)).thenReturn(tag);
        when(mapper.toDTO(tag))
                .thenAnswer(invocation -> createTagResponse(tag));

        TagResponseDTO result = service.updateTag(
                userID, TAG_ID, dto
        );

        assertThat(result.name()).isEqualTo(NAME);

        verify(repository, never())
                .existsByCreatedBy_UuidAndName(any(), anyString());

        verify(repository).save(tag);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldUpdateTagWithMaximumAllowedFieldLengths() {
        Tag tag = prepareExistingTag();

        String name = "a".repeat(50);
        String icon = "b".repeat(50);

        UpdateTagDTO dto = new UpdateTagDTO(
                name, icon, null
        );

        when(repository.save(tag)).thenReturn(tag);
        when(mapper.toDTO(tag))
                .thenAnswer(invocation -> createTagResponse(tag));

        TagResponseDTO result = service.updateTag(
                userID, TAG_ID, dto
        );

        assertThat(result.name()).hasSize(50);
        assertThat(result.icon()).hasSize(50);

        assertThat(tag.getName()).isEqualTo(name);
        assertThat(tag.getIcon()).isEqualTo(icon);

        verify(repository).save(tag);

        verifyNoInteractions(queryCacheService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t", "\n"})
    void shouldRejectUpdatingTagWithInvalidName(String name) {
        Tag tag = prepareExistingTag();

        UpdateTagDTO dto = new UpdateTagDTO(
                name, null, null
        );

        assertThatThrownBy(() -> service.updateTag(
                userID, TAG_ID, dto
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Nome da tag inválido");

        assertThat(tag.getName()).isEqualTo(NAME);

        verify(repository, never()).save(any(Tag.class));
        verifyNoInteractions(mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectUpdatingTagWithNameExceedingLimit() {
        Tag tag = prepareExistingTag();

        UpdateTagDTO dto = new UpdateTagDTO(
                "a".repeat(51), null, null
        );

        assertThatThrownBy(() -> service.updateTag(
                userID, TAG_ID, dto
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Nome da tag inválido");

        assertThat(tag.getName()).isEqualTo(NAME);

        verify(repository, never()).save(any(Tag.class));
        verifyNoInteractions(mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectUpdatingTagWithDuplicateName() {
        Tag tag = prepareExistingTag();

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        when(repository.existsByCreatedBy_UuidAndName(
                userID, "Inverno"
        )).thenReturn(true);

        assertThatThrownBy(() -> service.updateTag(
                userID, TAG_ID, dto
        ))
                .isInstanceOf(TagAlreadyExistsException.class);

        assertThat(tag.getName()).isEqualTo(NAME);

        verify(repository, never()).save(any(Tag.class));
        verifyNoInteractions(mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectUpdatingTagWithIconExceedingLimit() {
        Tag tag = prepareExistingTag();

        UpdateTagDTO dto = new UpdateTagDTO(
                null, "a".repeat(51), null
        );

        assertThatThrownBy(() -> service.updateTag(
                userID, TAG_ID, dto
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Ícone inválido");

        assertThat(tag.getIcon()).isEqualTo(ICON);

        verify(repository, never()).save(any(Tag.class));
        verifyNoInteractions(mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectChangingTagVisibilityToDefault() {
        Tag tag = prepareExistingTag();

        UpdateTagDTO dto = new UpdateTagDTO(
                null, null, TagType.DEFAULT
        );

        assertThatThrownBy(() -> service.updateTag(
                userID, TAG_ID, dto
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Visibilidade inválida");

        assertThat(tag.getVisibility()).isEqualTo(TagType.PRIVATE);

        verify(repository, never()).save(any(Tag.class));
        verifyNoInteractions(mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectUpdatingDefaultTag() {
        authenticateUser(userID);

        Tag tag = createTag(
                TAG_ID, NAME, ICON, TagType.DEFAULT, null
        );

        when(repository.findById(TAG_ID))
                .thenReturn(Optional.of(tag));

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        assertThatThrownBy(() -> service.updateTag(
                userID, TAG_ID, dto
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Tags padrão não podem ser alteradas");

        assertThat(tag.getName()).isEqualTo(NAME);

        verify(repository, never()).save(any(Tag.class));
        verifyNoInteractions(mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectUpdatingAnotherUsersTag() {
        authenticateUser(userID);

        User anotherUser = new User();
        anotherUser.setUuid(UUID.randomUUID());

        Tag tag = createTag(
                TAG_ID, NAME, ICON, TagType.COMMUNITY, anotherUser
        );

        when(repository.findById(TAG_ID))
                .thenReturn(Optional.of(tag));

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        assertThatThrownBy(() -> service.updateTag(
                userID, TAG_ID, dto
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        assertThat(tag.getName()).isEqualTo(NAME);

        verify(repository, never()).save(any(Tag.class));
        verifyNoInteractions(mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectUpdatingNonexistentTag() {
        authenticateUser(userID);

        when(repository.findById(TAG_ID))
                .thenReturn(Optional.empty());

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        assertThatThrownBy(() -> service.updateTag(
                userID, TAG_ID, dto
        ))
                .isInstanceOf(TagNotFoundException.class);

        verify(repository, never()).save(any(Tag.class));
        verifyNoInteractions(mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectUnauthenticatedTagUpdate() {
        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        assertThatThrownBy(() -> service.updateTag(
                userID, TAG_ID, dto
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectTagUpdateWithAnotherUserID() {
        authenticateUser(UUID.randomUUID());

        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        assertThatThrownBy(() -> service.updateTag(
                userID, TAG_ID, dto
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldReturnAllUserTags() {
        authenticateUser(userID);

        Tag firstTag = createTag(
                1, NAME, ICON, TagType.PRIVATE, user
        );

        Tag secondTag = createTag(
                2, "Inverno", "snowflake", TagType.COMMUNITY, user
        );

        TagResponseDTO firstDTO = createTagResponse(firstTag);
        TagResponseDTO secondDTO = createTagResponse(secondTag);

        when(repository.findAllByCreatedBy_UuidOrderByIdAsc(userID, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(firstTag, secondTag), FIRST_PAGE, 2));

        when(mapper.toDTO(firstTag)).thenReturn(firstDTO);
        when(mapper.toDTO(secondTag)).thenReturn(secondDTO);

        Page<TagResponseDTO> result = service.getAllUsersTags(userID, FIRST_PAGE);

        assertThat(result.getContent())
                .containsExactly(firstDTO, secondDTO);

        assertThat(result.getNumber()).isZero();
        assertThat(result.getSize()).isEqualTo(20);
        assertThat(result.getTotalElements()).isEqualTo(2);
        assertThat(result.getTotalPages()).isEqualTo(1);
        assertThat(result.isLast()).isTrue();

        verify(repository).findAllByCreatedBy_UuidOrderByIdAsc(userID, FIRST_PAGE);
        verify(mapper).toDTO(firstTag);
        verify(mapper).toDTO(secondTag);
        verifyNoInteractions(userRepository);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldReturnEmptyPageWhenUserHasNoTags() {
        authenticateUser(userID);

        when(repository.findAllByCreatedBy_UuidOrderByIdAsc(userID, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        Page<TagResponseDTO> result = service.getAllUsersTags(userID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getNumber()).isZero();
        assertThat(result.getSize()).isEqualTo(20);
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getTotalPages()).isZero();

        verify(repository).findAllByCreatedBy_UuidOrderByIdAsc(userID, FIRST_PAGE);
        verifyNoInteractions(mapper, userRepository);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectUnauthenticatedUserTagsAccess() {
        assertThatThrownBy(() -> service.getAllUsersTags(userID, FIRST_PAGE))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectAccessingAnotherUsersTags() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() -> service.getAllUsersTags(userID, FIRST_PAGE))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldReturnAllCommunityTags() {
        mockCommunityTagsCache();
        authenticateUser(userID);

        User anotherUser = new User();
        anotherUser.setUuid(UUID.randomUUID());

        Tag firstTag = createTag(
                1, NAME, ICON, TagType.COMMUNITY, user
        );

        Tag secondTag = createTag(
                2, "Inverno", "snowflake",
                TagType.COMMUNITY, anotherUser
        );

        TagResponseDTO firstDTO = createTagResponse(firstTag);
        TagResponseDTO secondDTO = createTagResponse(secondTag);

        when(repository.findAllByVisibilityOrderByIdAsc(TagType.COMMUNITY, FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(firstTag, secondTag), FIRST_PAGE, 2));

        when(repository.findAllById(List.of(firstTag.getId(), secondTag.getId())))
                .thenReturn(List.of(secondTag, firstTag));

        when(mapper.toDTO(firstTag)).thenReturn(firstDTO);
        when(mapper.toDTO(secondTag)).thenReturn(secondDTO);

        Page<TagResponseDTO> result =
                service.getAllCommunityTags(userID, FIRST_PAGE);

        assertThat(result.getContent())
                .containsExactly(firstDTO, secondDTO);

        assertThat(result.getNumber()).isZero();
        assertThat(result.getSize()).isEqualTo(20);
        assertThat(result.getTotalElements()).isEqualTo(2);
        assertThat(result.getTotalPages()).isEqualTo(1);
        assertThat(result.isLast()).isTrue();

        verify(repository).findAllByVisibilityOrderByIdAsc(TagType.COMMUNITY, FIRST_PAGE);
        verify(repository).findAllById(List.of(firstTag.getId(), secondTag.getId()));
        verify(mapper).toDTO(firstTag);
        verify(mapper).toDTO(secondTag);
        verifyNoInteractions(userRepository);
    }

    @Test
    void shouldReturnEmptyPageWhenNoCommunityTagsExist() {
        mockCommunityTagsCache();
        authenticateUser(userID);

        when(repository.findAllByVisibilityOrderByIdAsc(TagType.COMMUNITY, FIRST_PAGE))
                .thenReturn(Page.empty(FIRST_PAGE));

        Page<TagResponseDTO> result =
                service.getAllCommunityTags(userID, FIRST_PAGE);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getNumber()).isZero();
        assertThat(result.getSize()).isEqualTo(20);
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getTotalPages()).isZero();

        verify(repository).findAllByVisibilityOrderByIdAsc(TagType.COMMUNITY, FIRST_PAGE);
        verifyNoInteractions(mapper, userRepository);
    }

    @Test
    void shouldRejectUnauthenticatedCommunityTagsAccess() {
        assertThatThrownBy(() -> service.getAllCommunityTags(userID, FIRST_PAGE))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectCommunityTagsAccessWithAnotherUserID() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() -> service.getAllCommunityTags(userID, FIRST_PAGE))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldReturnRequestedPageOfUserTagsPreservingMetadata() {
        authenticateUser(userID);

        PageRequest pageable = PageRequest.of(1, 20);

        Tag tag = createTag(
                21, "Inverno", "snowflake", TagType.PRIVATE, user
        );

        TagResponseDTO expected = createTagResponse(tag);

        when(repository.findAllByCreatedBy_UuidOrderByIdAsc(userID, pageable))
                .thenReturn(new PageImpl<>(List.of(tag), pageable, 21));

        when(mapper.toDTO(tag)).thenReturn(expected);

        Page<TagResponseDTO> result =
                service.getAllUsersTags(userID, pageable);

        assertThat(result.getContent()).containsExactly(expected);
        assertThat(result.getNumber()).isEqualTo(1);
        assertThat(result.getSize()).isEqualTo(20);
        assertThat(result.getTotalElements()).isEqualTo(21);
        assertThat(result.getTotalPages()).isEqualTo(2);
        assertThat(result.isLast()).isTrue();
        assertThat(result.hasNext()).isFalse();

        verify(repository).findAllByCreatedBy_UuidOrderByIdAsc(userID, pageable);
        verify(mapper).toDTO(tag);
        verifyNoInteractions(userRepository);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldReturnEmptyUserTagPageBeyondLastPage() {
        authenticateUser(userID);

        PageRequest pageable = PageRequest.of(2, 20);

        when(repository.findAllByCreatedBy_UuidOrderByIdAsc(userID, pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 21));

        Page<TagResponseDTO> result =
                service.getAllUsersTags(userID, pageable);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getNumber()).isEqualTo(2);
        assertThat(result.getSize()).isEqualTo(20);
        assertThat(result.getTotalElements()).isEqualTo(21);
        assertThat(result.getTotalPages()).isEqualTo(2);
        assertThat(result.hasNext()).isFalse();

        verify(repository).findAllByCreatedBy_UuidOrderByIdAsc(userID, pageable);
        verifyNoInteractions(mapper, userRepository);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldReturnRequestedPageOfCommunityTagsPreservingMetadata() {
        mockCommunityTagsCache();
        authenticateUser(userID);

        PageRequest pageable = PageRequest.of(1, 20);

        Tag tag = createTag(
                21, "Inverno", "snowflake", TagType.COMMUNITY, user
        );

        TagResponseDTO expected = createTagResponse(tag);

        when(repository.findAllByVisibilityOrderByIdAsc(TagType.COMMUNITY, pageable))
                .thenReturn(new PageImpl<>(List.of(tag), pageable, 21));

        when(repository.findAllById(List.of(tag.getId())))
                .thenReturn(List.of(tag));

        when(mapper.toDTO(tag)).thenReturn(expected);

        Page<TagResponseDTO> result =
                service.getAllCommunityTags(userID, pageable);

        assertThat(result.getContent()).containsExactly(expected);
        assertThat(result.getNumber()).isEqualTo(1);
        assertThat(result.getSize()).isEqualTo(20);
        assertThat(result.getTotalElements()).isEqualTo(21);
        assertThat(result.getTotalPages()).isEqualTo(2);
        assertThat(result.isLast()).isTrue();
        assertThat(result.hasNext()).isFalse();

        verify(repository).findAllByVisibilityOrderByIdAsc(TagType.COMMUNITY, pageable);
        verify(repository).findAllById(List.of(tag.getId()));
        verify(mapper).toDTO(tag);
        verifyNoInteractions(userRepository);
    }

    @Test
    void shouldReturnEmptyCommunityTagPageBeyondLastPage() {
        mockCommunityTagsCache();
        authenticateUser(userID);

        PageRequest pageable = PageRequest.of(2, 20);

        when(repository.findAllByVisibilityOrderByIdAsc(TagType.COMMUNITY, pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 21));

        Page<TagResponseDTO> result =
                service.getAllCommunityTags(userID, pageable);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getNumber()).isEqualTo(2);
        assertThat(result.getSize()).isEqualTo(20);
        assertThat(result.getTotalElements()).isEqualTo(21);
        assertThat(result.getTotalPages()).isEqualTo(2);
        assertThat(result.hasNext()).isFalse();

        verify(repository).findAllByVisibilityOrderByIdAsc(TagType.COMMUNITY, pageable);
        verifyNoInteractions(mapper, userRepository);
    }

    @Test
    void shouldReturnAllDefaultTags() {
        mockDefaultTagsCache();
        authenticateUser(userID);

        Tag firstTag = createTag(
                1, "Família", "heart", TagType.DEFAULT, null
        );

        Tag secondTag = createTag(
                2, "Natureza", "leaf", TagType.DEFAULT, null
        );

        TagResponseDTO firstDTO = createTagResponse(firstTag);
        TagResponseDTO secondDTO = createTagResponse(secondTag);

        when(repository.findAllByVisibility(TagType.DEFAULT))
                .thenReturn(Set.of(firstTag, secondTag));

        when(mapper.toDTO(firstTag)).thenReturn(firstDTO);
        when(mapper.toDTO(secondTag)).thenReturn(secondDTO);

        Set<TagResponseDTO> result =
                service.getAllDefaultTags(userID);

        assertThat(result)
                .containsExactlyInAnyOrder(firstDTO, secondDTO);

        verify(repository).findAllByVisibility(TagType.DEFAULT);
        verify(mapper).toDTO(firstTag);
        verify(mapper).toDTO(secondTag);
    }

    @Test
    void shouldReturnEmptySetWhenNoDefaultTagsExist() {
        mockDefaultTagsCache();
        authenticateUser(userID);

        when(repository.findAllByVisibility(TagType.DEFAULT))
                .thenReturn(Set.of());

        Set<TagResponseDTO> result =
                service.getAllDefaultTags(userID);

        assertThat(result).isEmpty();

        verify(repository).findAllByVisibility(TagType.DEFAULT);
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedDefaultTagsAccess() {
        assertThatThrownBy(() -> service.getAllDefaultTags(userID))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectDefaultTagsAccessWithAnotherUserID() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() -> service.getAllDefaultTags(userID))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldDeleteOwnTagSuccessfully(TagType visibility) {
        authenticateUser(userID);

        Tag tag = createTag(
                TAG_ID, NAME, ICON, visibility, user
        );

        when(repository.findById(TAG_ID))
                .thenReturn(Optional.of(tag));

        service.deleteTag(userID, TAG_ID);

        verify(repository).findById(TAG_ID);
        verify(repository).delete(tag);

        verifyNoInteractions(userRepository, mapper);

        if (visibility == TagType.COMMUNITY) {
            verify(queryCacheService).invalidateAfterCommit(COMMUNITY_VERSION_KEY);
        } else {
            verifyNoInteractions(queryCacheService);
        }
    }

    @Test
    void shouldRejectDeletingDefaultTag() {
        authenticateUser(userID);

        Tag tag = createTag(
                TAG_ID, NAME, ICON, TagType.DEFAULT, null
        );

        when(repository.findById(TAG_ID))
                .thenReturn(Optional.of(tag));

        assertThatThrownBy(() -> service.deleteTag(
                userID, TAG_ID
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Tags padrão não podem ser excluídas");

        verify(repository, never()).delete(any(Tag.class));
        verifyNoInteractions(userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldRejectDeletingAnotherUsersTag(TagType visibility) {
        authenticateUser(userID);

        User anotherUser = new User();
        anotherUser.setUuid(UUID.randomUUID());

        Tag tag = createTag(
                TAG_ID, NAME, ICON, visibility, anotherUser
        );

        when(repository.findById(TAG_ID))
                .thenReturn(Optional.of(tag));

        assertThatThrownBy(() -> service.deleteTag(
                userID, TAG_ID
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verify(repository, never()).delete(any(Tag.class));
        verifyNoInteractions(userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectDeletingNonexistentTag() {
        authenticateUser(userID);

        when(repository.findById(TAG_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deleteTag(
                userID, TAG_ID
        ))
                .isInstanceOf(TagNotFoundException.class);

        verify(repository, never()).delete(any(Tag.class));
        verifyNoInteractions(userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectUnauthenticatedTagDeletion() {
        assertThatThrownBy(() -> service.deleteTag(
                userID, TAG_ID
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldRejectTagDeletionWithAnotherUserID() {
        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() -> service.deleteTag(
                userID, TAG_ID
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, userRepository, mapper);

        verifyNoInteractions(queryCacheService);
    }

    @Test
    void shouldReuseDefaultTagsCacheAcrossAuthenticatedUsers() {
        mockDefaultTagsCache();
        authenticateUser(userID);

        Tag tag = createTag(
                TAG_ID, "Natureza", ICON, TagType.DEFAULT, null
        );
        TagResponseDTO dto = createTagResponse(tag);

        when(repository.findAllByVisibility(TagType.DEFAULT))
                .thenReturn(Set.of(tag));
        when(mapper.toDTO(tag)).thenReturn(dto);

        Set<TagResponseDTO> first = service.getAllDefaultTags(userID);

        UUID anotherUserID = UUID.randomUUID();
        authenticateUser(anotherUserID);

        Set<TagResponseDTO> second =
                service.getAllDefaultTags(anotherUserID);

        assertThat(first).containsExactly(dto);
        assertThat(second).containsExactly(dto);

        verify(repository).findAllByVisibility(TagType.DEFAULT);
        verify(mapper).toDTO(tag);
        verify(queryCacheService, times(2)).getOrLoad(
                eq("default-tags"), any(), eq(DEFAULT_TAGS_CACHE_TTL), any()
        );
    }

    @Test
    void shouldUseCachedCommunityIdsAndReturnCurrentTagData() {
        mockCommunityTagsCache();
        authenticateUser(userID);

        Tag tag = createTag(
                TAG_ID, NAME, ICON, TagType.COMMUNITY, user
        );

        TagResponseDTO original = createTagResponse(tag);

        when(repository.findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, FIRST_PAGE
        )).thenReturn(new PageImpl<>(List.of(tag), FIRST_PAGE, 1));

        when(repository.findAllById(List.of(TAG_ID)))
                .thenReturn(List.of(tag));

        when(mapper.toDTO(tag))
                .thenAnswer(invocation -> createTagResponse(tag));

        Page<TagResponseDTO> first =
                service.getAllCommunityTags(userID, FIRST_PAGE);

        tag.setName("Inverno");

        UUID anotherUserID = UUID.randomUUID();
        authenticateUser(anotherUserID);

        Page<TagResponseDTO> second =
                service.getAllCommunityTags(anotherUserID, FIRST_PAGE);

        assertThat(first.getContent()).containsExactly(original);
        assertThat(second.getContent()).containsExactly(createTagResponse(tag));
        assertThat(second.getContent().getFirst().name()).isEqualTo("Inverno");
        assertThat(second.getTotalElements()).isEqualTo(1);

        verify(repository).findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, FIRST_PAGE
        );
        verify(repository, times(2)).findAllById(List.of(TAG_ID));
        verify(mapper, times(2)).toDTO(tag);
    }

    @Test
    void shouldNeverReturnTagThatBecamePrivateWhileItsIdIsCached() {
        mockCommunityTagsCache();
        authenticateUser(userID);

        Tag tag = createTag(
                TAG_ID, NAME, ICON, TagType.COMMUNITY, user
        );
        TagResponseDTO dto = createTagResponse(tag);

        when(repository.findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, FIRST_PAGE
        )).thenReturn(new PageImpl<>(List.of(tag), FIRST_PAGE, 1));
        when(repository.findAllById(List.of(TAG_ID)))
                .thenReturn(List.of(tag));
        when(mapper.toDTO(tag)).thenReturn(dto);

        Page<TagResponseDTO> first =
                service.getAllCommunityTags(userID, FIRST_PAGE);

        tag.setVisibility(TagType.PRIVATE);

        UUID anotherUserID = UUID.randomUUID();
        authenticateUser(anotherUserID);

        Page<TagResponseDTO> second =
                service.getAllCommunityTags(anotherUserID, FIRST_PAGE);

        assertThat(first.getContent()).containsExactly(dto);
        assertThat(second.getContent()).isEmpty();

        verify(repository).findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, FIRST_PAGE
        );
        verify(repository, times(2)).findAllById(List.of(TAG_ID));
        verify(mapper).toDTO(tag);
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void shouldNotReturnDeletedCommunityTagFromCachedIds() {
        mockCommunityTagsCache();
        authenticateUser(userID);

        Tag tag = createTag(
                TAG_ID, NAME, ICON, TagType.COMMUNITY, user
        );
        TagResponseDTO dto = createTagResponse(tag);

        when(repository.findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, FIRST_PAGE
        )).thenReturn(new PageImpl<>(List.of(tag), FIRST_PAGE, 1));

        when(repository.findAllById(List.of(TAG_ID)))
                .thenReturn(List.of(tag), List.of());

        when(mapper.toDTO(tag)).thenReturn(dto);

        Page<TagResponseDTO> first =
                service.getAllCommunityTags(userID, FIRST_PAGE);

        Page<TagResponseDTO> second =
                service.getAllCommunityTags(userID, FIRST_PAGE);

        assertThat(first.getContent()).containsExactly(dto);
        assertThat(second.getContent()).isEmpty();

        verify(repository).findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, FIRST_PAGE
        );
        verify(repository, times(2)).findAllById(List.of(TAG_ID));
        verify(mapper).toDTO(tag);
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void shouldUseSeparateCommunityCacheEntriesForDifferentPages() {
        mockCommunityTagsCache();
        authenticateUser(userID);

        PageRequest secondPage = PageRequest.of(1, 20);

        when(repository.findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, FIRST_PAGE
        )).thenReturn(Page.empty(FIRST_PAGE));
        when(repository.findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, secondPage
        )).thenReturn(Page.empty(secondPage));

        Page<TagResponseDTO> first =
                service.getAllCommunityTags(userID, FIRST_PAGE);

        Page<TagResponseDTO> second =
                service.getAllCommunityTags(userID, secondPage);

        service.getAllCommunityTags(userID, FIRST_PAGE);

        assertThat(first.getPageable()).isEqualTo(FIRST_PAGE);
        assertThat(second.getPageable()).isEqualTo(secondPage);

        verify(repository).findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, FIRST_PAGE
        );
        verify(repository).findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, secondPage
        );
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldReloadCommunityTagsWhenNamespaceVersionChanges() {
        mockCommunityTagsCache("version-before", "version-after");
        authenticateUser(userID);

        Tag tag = createTag(
                TAG_ID, NAME, ICON, TagType.COMMUNITY, user
        );
        TagResponseDTO dto = createTagResponse(tag);

        when(repository.findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, FIRST_PAGE
        )).thenReturn(
                Page.empty(FIRST_PAGE),
                new PageImpl<>(List.of(tag), FIRST_PAGE, 1)
        );

        when(repository.findAllById(List.of(TAG_ID)))
                .thenReturn(List.of(tag));
        when(mapper.toDTO(tag)).thenReturn(dto);

        Page<TagResponseDTO> first =
                service.getAllCommunityTags(userID, FIRST_PAGE);

        Page<TagResponseDTO> second =
                service.getAllCommunityTags(userID, FIRST_PAGE);

        assertThat(first.getContent()).isEmpty();
        assertThat(second.getContent()).containsExactly(dto);
        assertThat(second.getTotalElements()).isEqualTo(1);

        verify(repository, times(2)).findAllByVisibilityOrderByIdAsc(
                TagType.COMMUNITY, FIRST_PAGE
        );
        verify(repository).findAllById(List.of(TAG_ID));
        verify(mapper).toDTO(tag);
    }

    @Test
    void shouldInvalidateCommunityCacheWhenUpdatingCommunityTagName() {
        Tag tag = prepareExistingTag();
        tag.setVisibility(TagType.COMMUNITY);

        UpdateTagDTO dto = new UpdateTagDTO("Inverno", null, null);

        when(repository.save(tag)).thenReturn(tag);
        when(mapper.toDTO(tag))
                .thenAnswer(invocation -> createTagResponse(tag));

        TagResponseDTO result = service.updateTag(userID, TAG_ID, dto);

        assertThat(result.name()).isEqualTo("Inverno");
        assertThat(result.visibility()).isEqualTo(TagType.COMMUNITY);

        verify(repository).save(tag);
        verify(queryCacheService).invalidateAfterCommit(COMMUNITY_VERSION_KEY);
    }

    @Test
    void shouldInvalidateCommunityCacheWhenUpdatingCommunityTagIcon() {
        Tag tag = prepareExistingTag();
        tag.setVisibility(TagType.COMMUNITY);

        UpdateTagDTO dto = new UpdateTagDTO(null, "snowflake", null);

        when(repository.save(tag)).thenReturn(tag);
        when(mapper.toDTO(tag))
                .thenAnswer(invocation -> createTagResponse(tag));

        TagResponseDTO result = service.updateTag(userID, TAG_ID, dto);

        assertThat(result.icon()).isEqualTo("snowflake");
        assertThat(result.visibility()).isEqualTo(TagType.COMMUNITY);

        verify(repository).save(tag);
        verify(queryCacheService).invalidateAfterCommit(COMMUNITY_VERSION_KEY);
    }
}
