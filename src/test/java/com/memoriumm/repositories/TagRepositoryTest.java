package com.memoriumm.repositories;

import com.memoriumm.entities.Tag;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.enums.TagType;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@DataJpaTest
@Testcontainers
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE
)
class TagRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16");

    @Autowired
    private TagRepository repository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User user;
    private User anotherUser;

    @BeforeEach
    void setUp() {
        user = createUser();
        anotherUser = createUser();
    }

    private User createUser() {
        String username = "user" + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 16);

        User newUser = new User();

        newUser.setName("Maria Silva");
        newUser.setEmail(username + "@example.com");
        newUser.setUsername(username);
        newUser.setPassword("Password123#");
        newUser.setPrivacy(PrivacyTypes.PUBLIC);

        return userRepository.saveAndFlush(newUser);
    }

    private Tag createTag(
            String name,
            String icon,
            TagType visibility,
            User owner
    ) {
        Tag tag = new Tag();

        tag.setName(name);
        tag.setIcon(icon);
        tag.setVisibility(visibility);
        tag.setCreatedBy(owner);

        return repository.saveAndFlush(tag);
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void shouldReturnAllTagsCreatedByUser() {
        Tag privateTag = createTag(
                "Outono", "leaf", TagType.PRIVATE, user
        );

        Tag communityTag = createTag(
                "Inverno", "snowflake", TagType.COMMUNITY, user
        );

        createTag(
                "Verão", "sun", TagType.PRIVATE, anotherUser
        );

        createTag(
                "Primavera", "flower", TagType.COMMUNITY, anotherUser
        );

        createTag(
                "Default Test", "heart", TagType.DEFAULT, null
        );

        flushAndClear();

        Set<Tag> result = repository.findAllByCreatedBy_Uuid(
                user.getUuid()
        );

        assertThat(result)
                .extracting(Tag::getId)
                .containsExactlyInAnyOrder(
                        privateTag.getId(),
                        communityTag.getId()
                );
    }

    @Test
    void shouldReturnEmptySetWhenUserHasNoTags() {
        createTag(
                "Outono", "leaf", TagType.PRIVATE, anotherUser
        );

        createTag(
                "Inverno", "snowflake", TagType.COMMUNITY, anotherUser
        );

        flushAndClear();

        Set<Tag> result = repository.findAllByCreatedBy_Uuid(
                user.getUuid()
        );

        assertThat(result).isEmpty();
    }

    @Test
    void shouldReturnEmptySetForNonexistentUser() {
        createTag(
                "Outono", "leaf", TagType.PRIVATE, user
        );

        flushAndClear();

        Set<Tag> result = repository.findAllByCreatedBy_Uuid(
                UUID.randomUUID()
        );

        assertThat(result).isEmpty();
    }

    @Test
    void shouldReturnCorrectTagWhenDifferentUsersHaveSameTagName() {
        Tag ownTag = createTag(
                "Outono", "leaf", TagType.PRIVATE, user
        );

        createTag(
                "Outono", "heart", TagType.COMMUNITY, anotherUser
        );

        flushAndClear();

        Set<Tag> result = repository.findAllByCreatedBy_Uuid(
                user.getUuid()
        );

        assertThat(result)
                .extracting(Tag::getId)
                .containsExactly(ownTag.getId());
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldReturnOnlyTagsWithRequestedVisibility(
            TagType visibility
    ) {
        Tag firstTag = createTag(
                "Outono", "leaf", visibility, user
        );

        Tag secondTag = createTag(
                "Inverno", "snowflake", visibility, anotherUser
        );

        TagType otherVisibility = visibility == TagType.PRIVATE
                ? TagType.COMMUNITY
                : TagType.PRIVATE;

        createTag(
                "Verão", "sun", otherVisibility, user
        );

        createTag(
                "Default Test", "heart", TagType.DEFAULT, null
        );

        flushAndClear();

        Set<Tag> result = repository.findAllByVisibility(visibility);

        assertThat(result)
                .extracting(Tag::getId)
                .containsExactlyInAnyOrder(
                        firstTag.getId(),
                        secondTag.getId()
                );

        assertThat(result)
                .allMatch(tag -> tag.getVisibility() == visibility);
    }

    @Test
    void shouldReturnDefaultTagsWithoutOwner() {
        Tag firstTag = createTag(
                "Default Test One", "heart", TagType.DEFAULT, null
        );

        Tag secondTag = createTag(
                "Default Test Two", "leaf", TagType.DEFAULT, null
        );

        createTag(
                "Outono", "leaf", TagType.PRIVATE, user
        );

        createTag(
                "Inverno", "snowflake", TagType.COMMUNITY, anotherUser
        );

        flushAndClear();

        Set<Tag> result = repository.findAllByVisibility(
                TagType.DEFAULT
        );

        assertThat(result)
                .extracting(Tag::getId)
                .contains(firstTag.getId(), secondTag.getId());

        assertThat(result)
                .allMatch(tag -> tag.getVisibility() == TagType.DEFAULT);

        assertThat(result)
                .allMatch(tag -> tag.getCreatedBy() == null);
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldReturnEmptySetWhenRequestedVisibilityHasNoTags(
            TagType visibility
    ) {
        TagType otherVisibility = visibility == TagType.PRIVATE
                ? TagType.COMMUNITY
                : TagType.PRIVATE;

        createTag(
                "Outono", "leaf", otherVisibility, user
        );

        flushAndClear();

        Set<Tag> result = repository.findAllByVisibility(visibility);

        assertThat(result).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(
            value = TagType.class,
            names = {"PRIVATE", "COMMUNITY"}
    )
    void shouldReturnTrueWhenUserAlreadyHasTagWithName(
            TagType visibility
    ) {
        createTag(
                "Outono", "leaf", visibility, user
        );

        flushAndClear();

        boolean result = repository.existsByCreatedBy_UuidAndName(
                user.getUuid(), "Outono"
        );

        assertThat(result).isTrue();
    }

    @Test
    void shouldReturnFalseWhenTagNameDoesNotExist() {
        createTag(
                "Outono", "leaf", TagType.PRIVATE, user
        );

        flushAndClear();

        boolean result = repository.existsByCreatedBy_UuidAndName(
                user.getUuid(), "Inverno"
        );

        assertThat(result).isFalse();
    }

    @Test
    void shouldReturnFalseWhenTagBelongsToAnotherUser() {
        createTag(
                "Outono", "leaf", TagType.COMMUNITY, anotherUser
        );

        flushAndClear();

        boolean result = repository.existsByCreatedBy_UuidAndName(
                user.getUuid(), "Outono"
        );

        assertThat(result).isFalse();
    }

    @Test
    void shouldReturnFalseWhenUserDoesNotExist() {
        createTag(
                "Outono", "leaf", TagType.PRIVATE, user
        );

        flushAndClear();

        boolean result = repository.existsByCreatedBy_UuidAndName(
                UUID.randomUUID(), "Outono"
        );

        assertThat(result).isFalse();
    }

    @Test
    void shouldReturnFalseWhenOnlyDefaultTagHasRequestedName() {
        createTag(
                "Default Test", "heart", TagType.DEFAULT, null
        );

        flushAndClear();

        boolean result = repository.existsByCreatedBy_UuidAndName(
                user.getUuid(), "Default Test"
        );

        assertThat(result).isFalse();
    }

    @Test
    void shouldRejectDuplicateTagNameForSameUser() {
        createTag(
                "Outono", "leaf", TagType.PRIVATE, user
        );

        assertThatThrownBy(() -> createTag(
                "Outono", "heart", TagType.COMMUNITY, user
        ))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldAllowSameTagNameForDifferentUsers() {
        Tag firstTag = createTag(
                "Outono", "leaf", TagType.PRIVATE, user
        );

        Tag secondTag = createTag(
                "Outono", "heart", TagType.PRIVATE, anotherUser
        );

        flushAndClear();

        assertThat(firstTag.getId())
                .isNotEqualTo(secondTag.getId());

        assertThat(repository.findById(firstTag.getId()))
                .isPresent();

        assertThat(repository.findById(secondTag.getId()))
                .isPresent();
    }

    @Test
    void shouldPersistTagWithMaximumAllowedFieldLengths() {
        String name = "a".repeat(50);
        String icon = "b".repeat(50);

        Tag tag = createTag(
                name, icon, TagType.PRIVATE, user
        );

        flushAndClear();

        Tag persistedTag = repository.findById(tag.getId())
                .orElseThrow();

        assertThat(persistedTag.getName()).isEqualTo(name);
        assertThat(persistedTag.getIcon()).isEqualTo(icon);
        assertThat(persistedTag.getVisibility())
                .isEqualTo(TagType.PRIVATE);

        assertThat(persistedTag.getCreatedBy().getUuid())
                .isEqualTo(user.getUuid());
    }

    @Test
    void shouldPersistTagWithoutIcon() {
        Tag tag = createTag(
                "Outono", null, TagType.PRIVATE, user
        );

        flushAndClear();

        Tag persistedTag = repository.findById(tag.getId())
                .orElseThrow();

        assertThat(persistedTag.getIcon()).isNull();
    }

    @Test
    void shouldDeletePersistedTag() {
        Tag tag = createTag(
                "Outono", "leaf", TagType.PRIVATE, user
        );

        Integer tagID = tag.getId();

        repository.delete(tag);

        flushAndClear();

        assertThat(repository.findById(tagID)).isEmpty();

        assertThat(repository.existsByCreatedBy_UuidAndName(
                user.getUuid(), "Outono"
        )).isFalse();
    }
}
