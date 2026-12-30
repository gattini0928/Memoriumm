package com.memoriumm.controllers;

import com.memoriumm.config.SecurityConfig;
import com.memoriumm.dtos.CreateTagDTO;
import com.memoriumm.dtos.TagResponseDTO;
import com.memoriumm.dtos.UpdateTagDTO;
import com.memoriumm.enums.TagType;
import com.memoriumm.exception.GlobalExceptionHandler;
import com.memoriumm.exception.TagAlreadyExistsException;
import com.memoriumm.exception.TagNotFoundException;
import com.memoriumm.exception.UserNotFoundException;
import com.memoriumm.services.TagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import com.memoriumm.config.RateLimitTestConfig;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

@WebMvcTest(TagController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, RateLimitTestConfig.class})
class TagControllerTest {

    @Autowired
    private MockMvcTester mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TagService service;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private UUID userID;

    private static final int TAG_ID = 1;
    private static final String NAME = "Outono";
    private static final String ICON = "leaf";

    @BeforeEach
    void setUp() {
        userID = UUID.randomUUID();
    }

    private TagResponseDTO createTagResponse(
            int id,
            String name,
            String icon,
            TagType visibility
    ) {
        return new TagResponseDTO(
                id, name, icon, visibility
        );
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldRegisterTagSuccessfully(TagType visibility) throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                NAME, ICON, visibility
        );

        TagResponseDTO response = createTagResponse(
                TAG_ID, NAME, ICON, visibility
        );

        when(service.register(
                userID, NAME, ICON, visibility
        )).thenReturn(response);

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        assertThat(result).bodyJson()
                .extractingPath("$.id")
                .isEqualTo(TAG_ID);

        assertThat(result).bodyJson()
                .extractingPath("$.name")
                .isEqualTo(NAME);

        assertThat(result).bodyJson()
                .extractingPath("$.icon")
                .isEqualTo(ICON);

        assertThat(result).bodyJson()
                .extractingPath("$.visibility")
                .isEqualTo(visibility.name());

        verify(service).register(
                userID, NAME, ICON, visibility
        );
    }

    @Test
    void shouldRegisterTagWithoutIcon() throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                NAME, null, TagType.PRIVATE
        );

        TagResponseDTO response = createTagResponse(
                TAG_ID, NAME, null, TagType.PRIVATE
        );

        when(service.register(
                userID, NAME, null, TagType.PRIVATE
        )).thenReturn(response);

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        assertThat(result).bodyJson()
                .extractingPath("$.name")
                .isEqualTo(NAME);

        verify(service).register(
                userID, NAME, null, TagType.PRIVATE
        );
    }

    @Test
    void shouldRegisterTagWithMaximumAllowedFieldLengths() throws Exception {
        String name = "a".repeat(50);
        String icon = "b".repeat(50);

        CreateTagDTO dto = new CreateTagDTO(
                name, icon, TagType.COMMUNITY
        );

        TagResponseDTO response = createTagResponse(
                TAG_ID, name, icon, TagType.COMMUNITY
        );

        when(service.register(
                userID, name, icon, TagType.COMMUNITY
        )).thenReturn(response);

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);

        verify(service).register(
                userID, name, icon, TagType.COMMUNITY
        );
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "\t", "\n"})
    void shouldRejectTagRegistrationWithInvalidName(
            String name
    ) throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                name, ICON, TagType.PRIVATE
        );

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("O nome é obrigatório");

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectTagRegistrationWithNameExceedingLimit() throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                "a".repeat(51), ICON, TagType.PRIVATE
        );

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("O nome deve ter até 50 caracteres");

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectTagRegistrationWithIconExceedingLimit() throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                NAME, "a".repeat(51), TagType.PRIVATE
        );

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo(
                        "O icon deve ter até 50 caracteres de comprimento"
                );

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectTagRegistrationWithoutVisibility() throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                NAME, ICON, null
        );

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("Visibilidade obrigatória");

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectTagRegistrationWithInvalidVisibilityValue() {
        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "name": "Outono",
                        "icon": "leaf",
                        "visibility": "INVALID"
                    }
                    """)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectDefaultTagRegistration() throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                NAME, ICON, TagType.DEFAULT
        );

        when(service.register(
                userID, NAME, ICON, TagType.DEFAULT
        )).thenThrow(
                new IllegalArgumentException("Visibilidade inválida")
        );

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("Visibilidade inválida");

        verify(service).register(
                userID, NAME, ICON, TagType.DEFAULT
        );
    }

    @Test
    void shouldRejectDuplicateTagRegistration() throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                NAME, ICON, TagType.PRIVATE
        );

        when(service.register(
                userID, NAME, ICON, TagType.PRIVATE
        )).thenThrow(new TagAlreadyExistsException(NAME));

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CONFLICT);

        verify(service).register(
                userID, NAME, ICON, TagType.PRIVATE
        );
    }

    @Test
    void shouldRejectTagRegistrationForNonexistentUser() throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                NAME, ICON, TagType.PRIVATE
        );

        when(service.register(
                userID, NAME, ICON, TagType.PRIVATE
        )).thenThrow(new UserNotFoundException());

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        verify(service).register(
                userID, NAME, ICON, TagType.PRIVATE
        );
    }

    @Test
    void shouldRejectTagRegistrationWhenAccessIsDenied() throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                NAME, ICON, TagType.PRIVATE
        );

        when(service.register(
                userID, NAME, ICON, TagType.PRIVATE
        )).thenThrow(new AccessDeniedException("Acesso negado"));

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        verify(service).register(
                userID, NAME, ICON, TagType.PRIVATE
        );
    }

    @Test
    void shouldRejectTagRegistrationWithoutRequestBody() {
        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectTagRegistrationWithMalformedJson() {
        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedTagRegistration() throws Exception {
        CreateTagDTO dto = new CreateTagDTO(
                NAME, ICON, TagType.PRIVATE
        );

        MvcTestResult result = mockMvc.post()
                .uri("/tags/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldUpdateTagSuccessfully() throws Exception {
        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", "snowflake", TagType.COMMUNITY
        );

        TagResponseDTO response = createTagResponse(
                TAG_ID, "Inverno", "snowflake", TagType.COMMUNITY
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenReturn(response);

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.id")
                .isEqualTo(TAG_ID);

        assertThat(result).bodyJson()
                .extractingPath("$.name")
                .isEqualTo("Inverno");

        assertThat(result).bodyJson()
                .extractingPath("$.icon")
                .isEqualTo("snowflake");

        assertThat(result).bodyJson()
                .extractingPath("$.visibility")
                .isEqualTo("COMMUNITY");

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldUpdateOnlyTagName() {
        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        TagResponseDTO response = createTagResponse(
                TAG_ID, "Inverno", ICON, TagType.PRIVATE
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenReturn(response);

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "name": "Inverno"
                    }
                    """)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.name")
                .isEqualTo("Inverno");

        assertThat(result).bodyJson()
                .extractingPath("$.icon")
                .isEqualTo(ICON);

        assertThat(result).bodyJson()
                .extractingPath("$.visibility")
                .isEqualTo("PRIVATE");

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldUpdateOnlyTagIcon() {
        UpdateTagDTO dto = new UpdateTagDTO(
                null, "heart", null
        );

        TagResponseDTO response = createTagResponse(
                TAG_ID, NAME, "heart", TagType.PRIVATE
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenReturn(response);

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "icon": "heart"
                    }
                    """)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.icon")
                .isEqualTo("heart");

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldUpdateOnlyTagVisibility() {
        UpdateTagDTO dto = new UpdateTagDTO(
                null, null, TagType.COMMUNITY
        );

        TagResponseDTO response = createTagResponse(
                TAG_ID, NAME, ICON, TagType.COMMUNITY
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenReturn(response);

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "visibility": "COMMUNITY"
                    }
                    """)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.visibility")
                .isEqualTo("COMMUNITY");

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldAcceptEmptyTagUpdate() {
        UpdateTagDTO dto = new UpdateTagDTO(
                null, null, null
        );

        TagResponseDTO response = createTagResponse(
                TAG_ID, NAME, ICON, TagType.PRIVATE
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenReturn(response);

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.name")
                .isEqualTo(NAME);

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldRejectTagUpdateWithInvalidName() throws Exception {
        UpdateTagDTO dto = new UpdateTagDTO(
                "", null, null
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenThrow(new IllegalArgumentException(
                        "Nome da tag inválido"
                ));

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("Nome da tag inválido");

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldRejectTagUpdateWithInvalidIcon() throws Exception {
        UpdateTagDTO dto = new UpdateTagDTO(
                null, "a".repeat(51), null
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenThrow(new IllegalArgumentException(
                        "Ícone inválido"
                ));

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("Ícone inválido");

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldRejectChangingTagVisibilityToDefault() throws Exception {
        UpdateTagDTO dto = new UpdateTagDTO(
                null, null, TagType.DEFAULT
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenThrow(new IllegalArgumentException(
                        "Visibilidade inválida"
                ));

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(result).bodyJson()
                .extractingPath("$.message")
                .isEqualTo("Visibilidade inválida");

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldRejectTagUpdateWithDuplicateName() throws Exception {
        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenThrow(new TagAlreadyExistsException("Inverno"));

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CONFLICT);

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldRejectUpdatingDefaultTag() throws Exception {
        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenThrow(new AccessDeniedException(
                        "Tags padrão não podem ser alteradas"
                ));

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldRejectUpdatingAnotherUsersTag() throws Exception {
        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenThrow(new AccessDeniedException("Acesso negado"));

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldRejectUpdatingNonexistentTag() throws Exception {
        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        when(service.updateTag(userID, TAG_ID, dto))
                .thenThrow(new TagNotFoundException());

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        verify(service).updateTag(userID, TAG_ID, dto);
    }

    @Test
    void shouldRejectTagUpdateWithInvalidTagID() {
        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", "invalid")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectTagUpdateWithInvalidVisibilityValue() {
        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                        "visibility": "INVALID"
                    }
                    """)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectTagUpdateWithoutRequestBody() {
        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectTagUpdateWithMalformedJson() {
        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedTagUpdate() throws Exception {
        UpdateTagDTO dto = new UpdateTagDTO(
                "Inverno", null, null
        );

        MvcTestResult result = mockMvc.patch()
                .uri("/tags/update/{tagID}", TAG_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturnAllUserTags() {
        TagResponseDTO firstTag = createTagResponse(
                1, NAME, ICON, TagType.PRIVATE
        );

        TagResponseDTO secondTag = createTagResponse(
                2, "Inverno", "snowflake", TagType.COMMUNITY
        );

        when(service.getAllUsersTags(eq(userID), any(Pageable.class)))
                .thenAnswer(invocation -> new PageImpl<>(List.of(firstTag, secondTag),
                        invocation.getArgument(1, Pageable.class), 2));

        MvcTestResult result = mockMvc.get()
                .uri("/tags/user/all")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].name")
                .asArray()
                .containsExactlyInAnyOrder(NAME, "Inverno");

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].visibility")
                .asArray()
                .containsExactlyInAnyOrder("PRIVATE", "COMMUNITY");

        verify(service).getAllUsersTags(eq(userID), argThat(pageable -> pageable.getPageNumber() == 0));
    }

    @Test
    void shouldReturnEmptyPageWhenUserHasNoTags() {
        when(service.getAllUsersTags(eq(userID), any(Pageable.class)))
                .thenAnswer(invocation -> Page.empty(invocation.getArgument(1, Pageable.class)));

        MvcTestResult result = mockMvc.get()
                .uri("/tags/user/all")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.content").asArray().isEmpty();
        assertThat(result).bodyJson().extractingPath("$.page.totalElements").isEqualTo(0);

        verify(service).getAllUsersTags(eq(userID), argThat(pageable -> pageable.getPageNumber() == 0));
    }

    @Test
    void shouldRejectUnauthenticatedUserTagsAccess() {
        MvcTestResult result = mockMvc.get()
                .uri("/tags/user/all")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturnAllCommunityTags() {
        TagResponseDTO firstTag = createTagResponse(
                1, NAME, ICON, TagType.COMMUNITY
        );

        TagResponseDTO secondTag = createTagResponse(
                2, "Inverno", "snowflake", TagType.COMMUNITY
        );

        when(service.getAllCommunityTags(eq(userID), any(Pageable.class)))
                .thenAnswer(invocation -> new PageImpl<>(List.of(firstTag, secondTag),
                        invocation.getArgument(1, Pageable.class), 2));

        MvcTestResult result = mockMvc.get()
                .uri("/tags/all")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].name")
                .asArray()
                .containsExactlyInAnyOrder(NAME, "Inverno");

        assertThat(result).bodyJson()
                .extractingPath("$.content[*].visibility")
                .asArray()
                .containsExactly("COMMUNITY", "COMMUNITY");

        verify(service).getAllCommunityTags(eq(userID), argThat(pageable -> pageable.getPageNumber() == 0));
    }

    @Test
    void shouldReturnEmptyPageWhenNoCommunityTagsExist() {
        when(service.getAllCommunityTags(eq(userID), any(Pageable.class)))
                .thenAnswer(invocation -> Page.empty(invocation.getArgument(1, Pageable.class)));

        MvcTestResult result = mockMvc.get()
                .uri("/tags/all")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.content").asArray().isEmpty();
        assertThat(result).bodyJson().extractingPath("$.page.totalElements").isEqualTo(0);

        verify(service).getAllCommunityTags(eq(userID), argThat(pageable -> pageable.getPageNumber() == 0));
    }

    @Test
    void shouldRejectUnauthenticatedCommunityTagsAccess() {
        MvcTestResult result = mockMvc.get()
                .uri("/tags/all")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldReturnAllDefaultTags() {
        TagResponseDTO firstTag = createTagResponse(
                1, "Família", "heart", TagType.DEFAULT
        );

        TagResponseDTO secondTag = createTagResponse(
                2, "Natureza", "leaf", TagType.DEFAULT
        );

        when(service.getAllDefaultTags(userID))
                .thenReturn(Set.of(firstTag, secondTag));

        MvcTestResult result = mockMvc.get()
                .uri("/tags/all/default")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);

        assertThat(result).bodyJson()
                .extractingPath("$[*].name")
                .asArray()
                .containsExactlyInAnyOrder("Família", "Natureza");

        assertThat(result).bodyJson()
                .extractingPath("$[*].visibility")
                .asArray()
                .containsExactly("DEFAULT", "DEFAULT");

        verify(service).getAllDefaultTags(userID);
    }

    @Test
    void shouldReturnEmptyArrayWhenNoDefaultTagsExist() {
        when(service.getAllDefaultTags(userID))
                .thenReturn(Set.of());

        MvcTestResult result = mockMvc.get()
                .uri("/tags/all/default")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().isEqualTo("[]");

        verify(service).getAllDefaultTags(userID);
    }

    @Test
    void shouldRejectUnauthenticatedDefaultTagsAccess() {
        MvcTestResult result = mockMvc.get()
                .uri("/tags/all/default")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }

    @Test
    void shouldDeleteTagSuccessfully() {
        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", TAG_ID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);

        verify(service).deleteTag(userID, TAG_ID);
    }

    @Test
    void shouldRejectDeletingDefaultTag() {
        doThrow(new AccessDeniedException(
                "Tags padrão não podem ser excluídas"
        )).when(service).deleteTag(userID, TAG_ID);

        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", TAG_ID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        verify(service).deleteTag(userID, TAG_ID);
    }

    @Test
    void shouldRejectDeletingAnotherUsersTag() {
        doThrow(new AccessDeniedException("Acesso negado"))
                .when(service).deleteTag(userID, TAG_ID);

        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", TAG_ID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);

        verify(service).deleteTag(userID, TAG_ID);
    }

    @Test
    void shouldRejectDeletingNonexistentTag() {
        doThrow(new TagNotFoundException())
                .when(service).deleteTag(userID, TAG_ID);

        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", TAG_ID)
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);

        verify(service).deleteTag(userID, TAG_ID);
    }

    @Test
    void shouldRejectTagDeletionWithInvalidTagID() {
        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", "invalid")
                .with(jwt().jwt(token ->
                        token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectUnauthenticatedTagDeletion() {
        MvcTestResult result = mockMvc.delete()
                .uri("/tags/delete/{tagID}", TAG_ID)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);

        verifyNoInteractions(service);
    }
    @Test
    void shouldReturnSecondPageOfUserTags() {
        TagResponseDTO tag = createTagResponse(3, NAME, ICON, TagType.PRIVATE);

        when(service.getAllUsersTags(eq(userID), any(Pageable.class)))
                .thenAnswer(invocation -> {
                    Pageable pageable = invocation.getArgument(1);
                    return new PageImpl<>(List.of(tag), pageable, pageable.getPageSize() + 1L);
                });

        MvcTestResult result = mockMvc.get()
                .uri("/tags/user/all?page=1")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.content[*].id")
                .asArray().containsExactly(3);
        assertThat(result).bodyJson().extractingPath("$.page.number").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.page.totalPages").isEqualTo(2);

        verify(service).getAllUsersTags(eq(userID), argThat(pageable -> pageable.getPageNumber() == 1));
    }

    @Test
    void shouldReturnSecondPageOfCommunityTags() {
        TagResponseDTO tag = createTagResponse(3, NAME, ICON, TagType.COMMUNITY);

        when(service.getAllCommunityTags(eq(userID), any(Pageable.class)))
                .thenAnswer(invocation -> {
                    Pageable pageable = invocation.getArgument(1);
                    return new PageImpl<>(List.of(tag), pageable, pageable.getPageSize() + 1L);
                });

        MvcTestResult result = mockMvc.get()
                .uri("/tags/all?page=1")
                .with(jwt().jwt(token -> token.subject(userID.toString())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.content[*].id")
                .asArray().containsExactly(3);
        assertThat(result).bodyJson().extractingPath("$.page.number").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.page.totalPages").isEqualTo(2);

        verify(service).getAllCommunityTags(eq(userID), argThat(pageable -> pageable.getPageNumber() == 1));
    }
}
