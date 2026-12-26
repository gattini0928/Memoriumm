package com.memoriumm.services;

import com.memoriumm.dtos.*;
import com.memoriumm.entities.FollowRequest;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.exception.*;
import com.memoriumm.mappers.UserMapper;
import com.memoriumm.repositories.FollowRequestRepository;
import com.memoriumm.repositories.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.assertj.core.api.Assertions.assertThat;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository repository;

    @Mock
    private FollowRequestRepository followRequestRepository;

    @Mock
    private UserMapper mapper;

    @Mock
    private S3Service s3Service;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtEncoder jwtEncoder;

    @InjectMocks
    private UserService service;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateUser(UUID uuid) {
        JwtAuthenticationToken authentication =
                mock(JwtAuthenticationToken.class);

        Jwt jwt = mock(Jwt.class);

        when(authentication.getToken()).thenReturn(jwt);
        when(jwt.getSubject()).thenReturn(uuid.toString());

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }

    private void authenticateForFollowStatus(UUID userID) {

        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .claim("sub", userID.toString())
                .build();

        SecurityContextHolder.getContext()
                .setAuthentication(
                        new JwtAuthenticationToken(jwt, List.of())
                );
    }

    @Test
    void shouldCreateUser() {

        String name = "Gabriel Gattini";
        String email = "teste@example.com";
        String username = "gattini0928";
        String password = "Password0928$";
        PrivacyTypes privacy = PrivacyTypes.PRIVATE;

        UserResponseDTO expectedDTO =
                mock(UserResponseDTO.class);

        when(passwordEncoder.encode(password))
                .thenReturn("encodedPassword");

        when(repository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(mapper.toDTO(any(User.class)))
                .thenReturn(expectedDTO);

        UserResponseDTO userResponseDTO =
                service.create(name, email, username, password, privacy);

        assertThat(userResponseDTO).isEqualTo(expectedDTO);

        verify(repository).save(any(User.class));
    }
    @Test
    void shouldRaiseEmailAlreadyExistsException() {

        String name = "Gabriel Gattini";
        String email = "teste@example.com";
        String username = "gattini0928";
        String password = "Password0928$";
        PrivacyTypes privacy = PrivacyTypes.PRIVATE;

        when(repository.existsByEmail(email)).thenReturn(true);

        assertThatThrownBy(() ->
                service.create(name, email, username, password, privacy)
        ).isInstanceOf(EmailAlreadyExistsException.class)
                .hasMessageContaining("já está cadastrado");
    }

    @Test
    void shouldRaiseUsernameAlreadyExistsException() {

        String name = "Gabriel Gattini";
        String email = "teste@example.com";
        String username = "gattini0928";
        String password = "Password0928$";
        PrivacyTypes privacy = PrivacyTypes.PRIVATE;

        when(repository.existsByUsername(username)).thenReturn(true);

        assertThatThrownBy(() ->
                service.create(name, email, username, password, privacy)
        ).isInstanceOf(UsernameAlreadyExistsException.class)
                .hasMessageContaining("usuário já está cadastrado");
    }

    @Test
    void shouldNotSaveUserWithInvalidName() {

        String name = "";
        String email = "teste@example.com";
        String username = "gattini0928";
        String password = "Password0928$";

        assertThatThrownBy(() ->
                service.create(name, email, username, password, PrivacyTypes.PRIVATE)
        ).isInstanceOf(InvalidNameException.class);

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldNotSaveUserWithInvalidEmail() {

        String name = "Gabriel Gattini";
        String email = "testeexample.com";
        String username = "gattini0928";
        String password = "Password0928$";

        assertThatThrownBy(() ->
                service.create(name, email, username, password, PrivacyTypes.PRIVATE)
        ).isInstanceOf(InvalidEmailException.class);

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldNotSaveUserWithInvalidUsername() {

        String name = "Gabriel Gattini";
        String email = "teste@example.com";
        String username = "ga";
        String password = "Password0928$";

        assertThatThrownBy(() ->
                service.create(name, email, username, password, PrivacyTypes.PRIVATE)
        ).isInstanceOf(InvalidUsernameException.class);

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldNotSaveUserWithInvalidPassword() {

        String name = "Gabriel Gattini";
        String email = "teste@example.com";
        String username = "gattini0928";
        String password = "Password0928";

        assertThatThrownBy(() ->
                service.create(name, email, username, password, PrivacyTypes.PRIVATE)
        ).isInstanceOf(InvalidCreatePasswordException.class);

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldAcceptNullPrivacy() {

        String name = "Gabriel Gattini";
        String email = "teste@example.com";
        String username = "gattini0928";
        String password = "Password0928$";

        service.create(name, email, username, password, null);

        verify(repository).save(argThat(user ->
                user.getPrivacy() == PrivacyTypes.PUBLIC
        ));

    }

    @Test
    void shouldLogIn() {

        String email = "teste@example.com";
        String password = "Password0928$";

        User user = new User();
        user.setUuid(UUID.randomUUID());
        user.setPassword("encodedPassword");

        when(repository.findByEmailOrUsername(email, email))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches(password, user.getPassword()))
                .thenReturn(true);

        Jwt jwt = mock(Jwt.class);

        when(jwt.getTokenValue())
                .thenReturn("fake-token");

        when(jwtEncoder.encode(any(JwtEncoderParameters.class)))
                .thenReturn(jwt);

        LoginResponseDTO loginResponseDTO = service.login(email, password);

        assertThat(loginResponseDTO)
                .isEqualTo(new LoginResponseDTO("fake-token", "Bearer"));

        verify(jwtEncoder).encode(argThat(parameters ->
                parameters.getClaims().getSubject()
                        .equals(user.getUuid().toString())

                        && parameters.getClaims().getExpiresAt()
                        .equals(parameters.getClaims().getIssuedAt()
                                .plus(1, ChronoUnit.HOURS))

                        && parameters.getJwsHeader().getAlgorithm()
                        .equals(MacAlgorithm.HS256)
        ));
    }

    @Test
    void shouldRejectEmailDoesNotExist() {

        String email = "teste@example.com";
        String password = "Password0928$";

        when(repository.findByEmailOrUsername(email, email))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.login(email, password)
        ).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Credenciais inválidas");
    }

    @Test
    void shouldRejectUsernameDoesNotExist() {

        String username = "teste@example.com";
        String password = "Password0928$";

        when(repository.findByEmailOrUsername(username, username))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.login(username, password)
        ).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Credenciais inválidas");
    }

    @Test
    void shouldRejectInvalidPassword() {

        String email = "teste@example.com";
        String password = "Password0928$";

        User user = new User();
        user.setUuid(UUID.randomUUID());
        user.setPassword("encodedPassword");

        when(repository.findByEmailOrUsername(email, email))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches(password, user.getPassword()))
                .thenReturn(false);

        assertThatThrownBy(() ->
                service.login(email, password)
        ).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Credenciais inválidas");
    }

    @Test
    void shouldReturnUserFindByID(){
        User user = new User();
        user.setUuid(UUID.randomUUID());

        UserResponseDTO expectedDTO = mock(UserResponseDTO.class);

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(mapper.toDTO(user))
                .thenReturn(expectedDTO);

        UserResponseDTO userResponseDTO = service.findUserById(user.getUuid());

        assertThat(userResponseDTO).isEqualTo(expectedDTO);
    }

    @Test
    void shouldRaiseUserNotFoundException() {

        UUID uuid = UUID.randomUUID();

        when(repository.findById(uuid))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.findUserById(uuid)
        ).isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining("Usuário não encontrado");
    }

    @Test
    void shouldUpdateProfile() {

        User user = new User();
        user.setUuid(UUID.randomUUID());

        String name = "Gabriel Gattini";
        String email = "teste@example.com";
        String username = "gattini0928";
        String bio = "Desenvolvedor de Software";
        PrivacyTypes privacy = PrivacyTypes.PRIVATE;

        UpdateProfileDTO updateProfileDTO =
                new UpdateProfileDTO(name, email, username, bio, privacy);


        authenticateUser(user.getUuid());

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        service.updateProfile(user.getUuid(), updateProfileDTO);

        assertThat(user.getName()).isEqualTo(name);
        assertThat(user.getEmail()).isEqualTo(email);
        assertThat(user.getUsername()).isEqualTo(username);
        assertThat(user.getBio()).isEqualTo(bio);
        assertThat(user.getPrivacy()).isEqualTo(privacy);

        verify(repository).save(user);
    }

    @Test
    void shouldRejectUpdateProfileUserNotFound() {

        UUID uuid = UUID.randomUUID();

        String name = "Gabriel Gattini";
        String email = "teste@example.com";
        String username = "gattini0928";
        String bio = "Desenvolvedor de Software";
        PrivacyTypes privacy = PrivacyTypes.PRIVATE;

        UpdateProfileDTO updateProfileDTO =
                new UpdateProfileDTO(name, email, username, bio, privacy);

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.updateProfile(uuid, updateProfileDTO)
        ).isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining("Usuário não encontrado");
    }

    @Test
    void shouldRejectUpdateProfileEmailAlreadyExists() {

        User user = new User();
        UUID uuid = UUID.randomUUID();

        String name = "Gabriel Gattini";
        String email = "teste@example.com";
        String username = "gattini0928";
        String bio = "Desenvolvedor de Software";
        PrivacyTypes privacy = PrivacyTypes.PRIVATE;

        UpdateProfileDTO updateProfileDTO =
                new UpdateProfileDTO(name, email, username, bio, privacy);

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.of(user));

        when(repository.existsByEmail(email))
                .thenReturn(true);

        assertThatThrownBy(() ->
                service.updateProfile(uuid, updateProfileDTO)
        ).isInstanceOf(EmailAlreadyExistsException.class)
                .hasMessageContaining("já está cadastrado");
    }

    @Test
    void shouldRejectUpdateProfileUsernameAlreadyExists() {

        User user = new User();
        UUID uuid = UUID.randomUUID();

        String name = "Gabriel Gattini";
        String email = "teste@example.com";
        String username = "gattini0928";
        String bio = "Desenvolvedor de Software";
        PrivacyTypes privacy = PrivacyTypes.PRIVATE;

        UpdateProfileDTO updateProfileDTO =
                new UpdateProfileDTO(name, email, username, bio, privacy);

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.of(user));

        when(repository.existsByUsername(username))
                .thenReturn(true);

        assertThatThrownBy(() ->
                service.updateProfile(uuid, updateProfileDTO)
        ).isInstanceOf(UsernameAlreadyExistsException.class)
                .hasMessageContaining("já está cadastrado");
    }

    @Test
    void shouldKeepUserInfosWhenGivenNullValues() {

        UUID uuid = UUID.randomUUID();

        User user = new User();
        user.setUuid(uuid);
        user.setName("Gabriel Gattini");
        user.setEmail("teste@example.com");
        user.setUsername("gattini0928");
        user.setBio("Desenvolvedor de Software");
        user.setPrivacy(PrivacyTypes.PRIVATE);

        UpdateProfileDTO dto =
                new UpdateProfileDTO(null, null, null, null, null);

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.of(user));

        service.updateProfile(uuid, dto);

        assertThat(user.getName()).isEqualTo("Gabriel Gattini");
        assertThat(user.getEmail()).isEqualTo("teste@example.com");
        assertThat(user.getUsername()).isEqualTo("gattini0928");
        assertThat(user.getBio()).isEqualTo("Desenvolvedor de Software");
        assertThat(user.getPrivacy()).isEqualTo(PrivacyTypes.PRIVATE);

        verify(repository).save(user);
    }

    @Test
    void shouldClearBioWhenBlank() {

        UUID uuid = UUID.randomUUID();

        User user = new User();
        user.setUuid(uuid);
        user.setBio("Minha bio anterior");

        UpdateProfileDTO updateProfileDTO =
                new UpdateProfileDTO(null, null, null, "   ", null);

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.of(user));

        service.updateProfile(uuid, updateProfileDTO);

        assertThat(user.getBio()).isNull();

        verify(repository).save(user);
    }

    @Test
    void shouldTrimBio() {

        UUID uuid = UUID.randomUUID();

        User user = new User();
        user.setUuid(uuid);

        UpdateProfileDTO updateProfileDTO =
                new UpdateProfileDTO(null, null, null,
                        "  Desenvolvedor de Software  ", null);

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.of(user));

        service.updateProfile(uuid, updateProfileDTO);

        assertThat(user.getBio())
                .isEqualTo("Desenvolvedor de Software");

        verify(repository).save(user);
    }

    @Test
    void shouldRejectUnauthorizedProfileUpdate() {

        UUID ownerUuid = UUID.randomUUID();
        UUID anotherUserUuid = UUID.randomUUID();

        UpdateProfileDTO updateProfileDTO =
                new UpdateProfileDTO(null, null, null, "Nova bio", null);

        authenticateUser(anotherUserUuid);

        assertThatThrownBy(() ->
                service.updateProfile(ownerUuid, updateProfileDTO)
        ).isInstanceOf(AccessDeniedException.class);

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldUpdatePassword() {

        UUID uuid = UUID.randomUUID();

        String currentPassword = "Password0928$";
        String newPassword = "NewPassword123#";

        User user = new User();
        user.setUuid(uuid);
        user.setPassword("encodedOldPassword");

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches(currentPassword, user.getPassword()))
                .thenReturn(true);

        when(passwordEncoder.encode(newPassword))
                .thenReturn("encodedNewPassword");

        service.updatePassword(uuid, currentPassword, newPassword);

        assertThat(user.getPassword())
                .isEqualTo("encodedNewPassword");

        verify(repository).save(user);
    }

    @Test
    void shouldRejectPasswordUpdateUserNotFound() {

        UUID uuid = UUID.randomUUID();

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.updatePassword(
                        uuid, "Password0928$", "NewPassword123#"
                )
        ).isInstanceOf(UserNotFoundException.class);

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectIncorrectCurrentPassword() {

        UUID uuid = UUID.randomUUID();

        String currentPassword = "WrongPassword123#";
        String newPassword = "NewPassword123#";

        User user = new User();
        user.setUuid(uuid);
        user.setPassword("encodedOldPassword");

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches(currentPassword, user.getPassword()))
                .thenReturn(false);

        assertThatThrownBy(() ->
                service.updatePassword(uuid, currentPassword, newPassword)
        ).isInstanceOf(InvalidPasswordException.class);

        assertThat(user.getPassword())
                .isEqualTo("encodedOldPassword");

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectInvalidNewPassword() {

        UUID uuid = UUID.randomUUID();

        String currentPassword = "Password0928$";
        String newPassword = "123";

        User user = new User();
        user.setUuid(uuid);
        user.setPassword("encodedOldPassword");

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.of(user));

        when(passwordEncoder.matches(currentPassword, user.getPassword()))
                .thenReturn(true);

        assertThatThrownBy(() ->
                service.updatePassword(uuid, currentPassword, newPassword)
        ).isInstanceOf(InvalidCreatePasswordException.class);

        assertThat(user.getPassword())
                .isEqualTo("encodedOldPassword");

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectUnauthorizedPasswordUpdate() {

        UUID ownerUuid = UUID.randomUUID();
        UUID anotherUserUuid = UUID.randomUUID();

        authenticateUser(anotherUserUuid);

        assertThatThrownBy(() ->
                service.updatePassword(
                        ownerUuid, "Password0928$", "NewPassword123#"
                )
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, passwordEncoder);
    }

    @Test
    void shouldUpdateProfilePicture() {

        UUID uuid = UUID.randomUUID();

        User user = new User();
        user.setUuid(uuid);

        MultipartFile photo = mock(MultipartFile.class);

        String newPicture = "profiles/new-picture.png";

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.of(user));

        when(s3Service.uploadProfilePicture(photo))
                .thenReturn(newPicture);

        service.updateProfilePicture(uuid, photo);

        assertThat(user.getProfilePicture())
                .isEqualTo(newPicture);

        verify(repository).save(user);
    }

    @Test
    void shouldRejectProfilePictureUpdateUserNotFound() {

        UUID uuid = UUID.randomUUID();

        MultipartFile photo = mock(MultipartFile.class);

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.updateProfilePicture(uuid, photo)
        ).isInstanceOf(UserNotFoundException.class);

        verify(repository, never()).save(any(User.class));

        verifyNoInteractions(s3Service);
    }

    @Test
    void shouldRejectUnauthorizedProfilePictureUpdate() {

        UUID ownerUuid = UUID.randomUUID();
        UUID anotherUserUuid = UUID.randomUUID();

        MultipartFile photo = mock(MultipartFile.class);

        authenticateUser(anotherUserUuid);

        assertThatThrownBy(() ->
                service.updateProfilePicture(ownerUuid, photo)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, s3Service);
    }

    @Test
    void shouldKeepProfilePictureWhenUploadFails() {

        UUID uuid = UUID.randomUUID();

        User user = new User();
        user.setUuid(uuid);
        user.setProfilePicture("profiles/old-picture.png");

        MultipartFile photo = mock(MultipartFile.class);

        authenticateUser(uuid);

        when(repository.findById(uuid))
                .thenReturn(Optional.of(user));

        when(s3Service.uploadProfilePicture(photo))
                .thenThrow(new IllegalStateException("Erro no upload"));

        assertThatThrownBy(() ->
                service.updateProfilePicture(uuid, photo)
        ).isInstanceOf(IllegalStateException.class);

        assertThat(user.getProfilePicture())
                .isEqualTo("profiles/old-picture.png");

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldFollowUser() {

        User user = new User();
        user.setUuid(UUID.randomUUID());
        user.setPrivacy(PrivacyTypes.PUBLIC);

        User follower = new User();
        follower.setUuid(UUID.randomUUID());

        authenticateUser(follower.getUuid());

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(repository.findById(follower.getUuid()))
                .thenReturn(Optional.of(follower));

        service.followUser(follower.getUuid(), user.getUuid());

        assertThat(user.getFollowers()).contains(follower);
        assertThat(follower.getFollowing()).contains(user);

        verify(followRequestRepository)
                .deleteByRequester_UuidAndRecipient_Uuid(
                        follower.getUuid(), user.getUuid()
                );

        verify(followRequestRepository, never())
                .save(any(FollowRequest.class));
    }

    @Test
    void shouldRejectSelfFollow() {

        UUID uuid = UUID.randomUUID();

        authenticateUser(uuid);

        assertThatThrownBy(() ->
                service.followUser(uuid, uuid)
        ).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Você não pode seguir a si mesmo");

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectFollowUserNotFound() {

        UUID followerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        authenticateUser(followerId);

        when(repository.findById(userId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.followUser(followerId, userId)
        ).isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void shouldRejectFollowerNotFound() {

        UUID followerId = UUID.randomUUID();

        User user = new User();
        user.setUuid(UUID.randomUUID());

        authenticateUser(followerId);

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(repository.findById(followerId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.followUser(followerId, user.getUuid())
        ).isInstanceOf(UserNotFoundException.class);

        assertThat(user.getFollowers()).isEmpty();
    }

    @Test
    void shouldRejectUnauthorizedFollow() {

        UUID followerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID anotherUserId = UUID.randomUUID();

        authenticateUser(anotherUserId);

        assertThatThrownBy(() ->
                service.followUser(followerId, userId)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository);
    }

    @Test
    void shouldUnfollowUser() {

        User user = new User();
        user.setUuid(UUID.randomUUID());

        User follower = new User();
        follower.setUuid(UUID.randomUUID());

        user.getFollowers().add(follower);
        follower.getFollowing().add(user);

        authenticateUser(follower.getUuid());

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(repository.findById(follower.getUuid()))
                .thenReturn(Optional.of(follower));

        service.unfollowUser(follower.getUuid(), user.getUuid());

        assertThat(user.getFollowers()).doesNotContain(follower);
        assertThat(follower.getFollowing()).doesNotContain(user);

        verify(followRequestRepository)
                .deleteByRequester_UuidAndRecipient_Uuid(
                        follower.getUuid(), user.getUuid()
                );
    }

    @Test
    void shouldRejectUnfollowUserNotFound() {

        UUID followerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        authenticateUser(followerId);

        when(repository.findById(userId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.unfollowUser(followerId, userId)
        ).isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void shouldRejectUnfollowFollowerNotFound() {

        UUID followerId = UUID.randomUUID();

        User user = new User();
        user.setUuid(UUID.randomUUID());

        authenticateUser(followerId);

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(repository.findById(followerId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.unfollowUser(followerId, user.getUuid())
        ).isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void shouldRejectUnauthorizedUnfollow() {

        UUID followerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID anotherUserId = UUID.randomUUID();

        authenticateUser(anotherUserId);

        assertThatThrownBy(() ->
                service.unfollowUser(followerId, userId)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRequestToFollowPrivateUser() {

        User user = new User();
        user.setUuid(UUID.randomUUID());
        user.setPrivacy(PrivacyTypes.PRIVATE);

        User follower = new User();
        follower.setUuid(UUID.randomUUID());

        authenticateUser(follower.getUuid());

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(repository.findById(follower.getUuid()))
                .thenReturn(Optional.of(follower));

        service.followUser(follower.getUuid(), user.getUuid());

        assertThat(user.getFollowers()).isEmpty();
        assertThat(follower.getFollowing()).isEmpty();

        verify(followRequestRepository).save(
                argThat(request ->
                        request.getRequester().equals(follower)
                                && request.getRecipient().equals(user)
                )
        );
    }

    @Test
    void shouldNotDuplicateFollowRequest() {

        User user = new User();
        user.setUuid(UUID.randomUUID());
        user.setPrivacy(PrivacyTypes.PRIVATE);

        User follower = new User();
        follower.setUuid(UUID.randomUUID());

        authenticateUser(follower.getUuid());

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(repository.findById(follower.getUuid()))
                .thenReturn(Optional.of(follower));

        when(followRequestRepository
                .existsByRequester_UuidAndRecipient_Uuid(
                        follower.getUuid(), user.getUuid()
                )).thenReturn(true);

        service.followUser(follower.getUuid(), user.getUuid());

        verify(followRequestRepository, never())
                .save(any(FollowRequest.class));

        assertThat(user.getFollowers()).isEmpty();
        assertThat(follower.getFollowing()).isEmpty();
    }

    @Test
    void shouldNotFollowUserAgain() {

        User user = new User();
        user.setUuid(UUID.randomUUID());

        User follower = new User();
        follower.setUuid(UUID.randomUUID());

        user.getFollowers().add(follower);
        follower.getFollowing().add(user);

        authenticateUser(follower.getUuid());

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(repository.findById(follower.getUuid()))
                .thenReturn(Optional.of(follower));

        service.followUser(follower.getUuid(), user.getUuid());

        assertThat(user.getFollowers()).containsExactly(follower);
        assertThat(follower.getFollowing()).containsExactly(user);

        verifyNoInteractions(followRequestRepository);
    }

    @Test
    void shouldCancelPendingFollowRequest() {

        User user = new User();
        user.setUuid(UUID.randomUUID());
        user.setPrivacy(PrivacyTypes.PRIVATE);

        User follower = new User();
        follower.setUuid(UUID.randomUUID());

        authenticateUser(follower.getUuid());

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(repository.findById(follower.getUuid()))
                .thenReturn(Optional.of(follower));

        service.unfollowUser(follower.getUuid(), user.getUuid());

        verify(followRequestRepository)
                .deleteByRequester_UuidAndRecipient_Uuid(
                        follower.getUuid(), user.getUuid()
                );

        assertThat(user.getFollowers()).isEmpty();
        assertThat(follower.getFollowing()).isEmpty();
    }

    @Test
    void shouldReturnAllFollowRequests() {

        UUID userId = UUID.randomUUID();

        User requester = new User();
        requester.setUuid(UUID.randomUUID());

        FollowRequest request = new FollowRequest();
        request.setUuid(UUID.randomUUID());
        request.setRequester(requester);
        request.setCreatedAt(LocalDateTime.now());

        UserResponseDTO requesterDTO = mock(UserResponseDTO.class);

        authenticateUser(userId);

        when(followRequestRepository.findAllByRecipient_Uuid(userId))
                .thenReturn(List.of(request));

        when(mapper.toDTO(requester))
                .thenReturn(requesterDTO);

        List<FollowRequestDTO> result =
                service.getAllFollowRequests(userId);

        assertThat(result).hasSize(1);

        assertThat(result.getFirst().uuid())
                .isEqualTo(request.getUuid());

        assertThat(result.getFirst().requester())
                .isEqualTo(requesterDTO);

        assertThat(result.getFirst().createdAt())
                .isEqualTo(request.getCreatedAt());
    }

    @Test
    void shouldReturnEmptyFollowRequests() {

        UUID userId = UUID.randomUUID();

        authenticateUser(userId);

        when(followRequestRepository.findAllByRecipient_Uuid(userId))
                .thenReturn(List.of());

        assertThat(service.getAllFollowRequests(userId))
                .isEmpty();
    }

    @Test
    void shouldRejectUnauthorizedFollowRequestsAccess() {

        UUID userId = UUID.randomUUID();

        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.getAllFollowRequests(userId)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(followRequestRepository);
    }

    @Test
    void shouldAcceptFollowRequest() {

        User recipient = new User();
        recipient.setUuid(UUID.randomUUID());

        User requester = new User();
        requester.setUuid(UUID.randomUUID());

        FollowRequest request = new FollowRequest();
        request.setUuid(UUID.randomUUID());
        request.setRecipient(recipient);
        request.setRequester(requester);

        authenticateUser(recipient.getUuid());

        when(followRequestRepository.findById(request.getUuid()))
                .thenReturn(Optional.of(request));

        service.acceptFollowRequest(
                recipient.getUuid(), request.getUuid()
        );

        assertThat(recipient.getFollowers()).contains(requester);
        assertThat(requester.getFollowing()).contains(recipient);

        verify(followRequestRepository).delete(request);
    }

    @Test
    void shouldRejectAcceptWhenFollowRequestNotFound() {

        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        authenticateUser(userId);

        when(followRequestRepository.findById(requestId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.acceptFollowRequest(userId, requestId)
        ).isInstanceOf(FollowRequestNotFoundException.class);

        verify(followRequestRepository, never())
                .delete(any(FollowRequest.class));
    }

    @Test
    void shouldRejectAcceptWhenUserIsNotRecipient() {

        UUID anotherUserId = UUID.randomUUID();

        User recipient = new User();
        recipient.setUuid(UUID.randomUUID());

        User requester = new User();
        requester.setUuid(UUID.randomUUID());

        FollowRequest request = new FollowRequest();
        request.setUuid(UUID.randomUUID());
        request.setRecipient(recipient);
        request.setRequester(requester);

        authenticateUser(anotherUserId);

        when(followRequestRepository.findById(request.getUuid()))
                .thenReturn(Optional.of(request));

        assertThatThrownBy(() ->
                service.acceptFollowRequest(
                        anotherUserId, request.getUuid()
                )
        ).isInstanceOf(AccessDeniedException.class);

        assertThat(recipient.getFollowers()).isEmpty();
        assertThat(requester.getFollowing()).isEmpty();

        verify(followRequestRepository, never())
                .delete(any(FollowRequest.class));
    }

    @Test
    void shouldRejectUnauthorizedAcceptFollowRequest() {

        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.acceptFollowRequest(userId, requestId)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(followRequestRepository);
    }

    @Test
    void shouldRejectFollowRequest() {

        User recipient = new User();
        recipient.setUuid(UUID.randomUUID());

        User requester = new User();
        requester.setUuid(UUID.randomUUID());

        FollowRequest request = new FollowRequest();
        request.setUuid(UUID.randomUUID());
        request.setRecipient(recipient);
        request.setRequester(requester);

        authenticateUser(recipient.getUuid());

        when(followRequestRepository.findById(request.getUuid()))
                .thenReturn(Optional.of(request));

        service.rejectFollowRequest(
                recipient.getUuid(), request.getUuid()
        );

        assertThat(recipient.getFollowers()).isEmpty();
        assertThat(requester.getFollowing()).isEmpty();

        verify(followRequestRepository).delete(request);
    }

    @Test
    void shouldRejectWhenFollowRequestNotFound() {

        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        authenticateUser(userId);

        when(followRequestRepository.findById(requestId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.rejectFollowRequest(userId, requestId)
        ).isInstanceOf(FollowRequestNotFoundException.class);

        verify(followRequestRepository, never())
                .delete(any(FollowRequest.class));
    }

    @Test
    void shouldRejectWhenUserIsNotRecipient() {

        UUID anotherUserId = UUID.randomUUID();

        User recipient = new User();
        recipient.setUuid(UUID.randomUUID());

        FollowRequest request = new FollowRequest();
        request.setUuid(UUID.randomUUID());
        request.setRecipient(recipient);

        authenticateUser(anotherUserId);

        when(followRequestRepository.findById(request.getUuid()))
                .thenReturn(Optional.of(request));

        assertThatThrownBy(() ->
                service.rejectFollowRequest(
                        anotherUserId, request.getUuid()
                )
        ).isInstanceOf(AccessDeniedException.class);

        verify(followRequestRepository, never())
                .delete(any(FollowRequest.class));
    }

    @Test
    void shouldRejectUnauthorizedRejectFollowRequest() {

        UUID userId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        authenticateUser(UUID.randomUUID());

        assertThatThrownBy(() ->
                service.rejectFollowRequest(userId, requestId)
        ).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(followRequestRepository);
    }

    @Test
    void shouldReturnAllUserFollowers() {

        User user = new User();
        user.setUuid(UUID.randomUUID());

        User follower1 = new User();
        follower1.setUuid(UUID.randomUUID());

        User follower2 = new User();
        follower2.setUuid(UUID.randomUUID());

        user.getFollowers().add(follower1);
        user.getFollowers().add(follower2);

        UserResponseDTO dto1 = mock(UserResponseDTO.class);
        UserResponseDTO dto2 = mock(UserResponseDTO.class);

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(mapper.toDTO(follower1)).thenReturn(dto1);
        when(mapper.toDTO(follower2)).thenReturn(dto2);

        Set<UserResponseDTO> result =
                service.getAllUserFollowers(user.getUuid());

        assertThat(result).containsExactlyInAnyOrder(dto1, dto2);
    }

    @Test
    void shouldReturnEmptyFollowers() {

        User user = new User();
        user.setUuid(UUID.randomUUID());

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        Set<UserResponseDTO> result =
                service.getAllUserFollowers(user.getUuid());

        assertThat(result).isEmpty();

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectGetFollowersUserNotFound() {

        UUID uuid = UUID.randomUUID();

        when(repository.findById(uuid))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.getAllUserFollowers(uuid)
        ).isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldReturnAllUserFollowing() {

        User user = new User();
        user.setUuid(UUID.randomUUID());

        User following1 = new User();
        following1.setUuid(UUID.randomUUID());

        User following2 = new User();
        following2.setUuid(UUID.randomUUID());

        user.getFollowing().add(following1);
        user.getFollowing().add(following2);

        UserResponseDTO dto1 = mock(UserResponseDTO.class);
        UserResponseDTO dto2 = mock(UserResponseDTO.class);

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        when(mapper.toDTO(following1)).thenReturn(dto1);
        when(mapper.toDTO(following2)).thenReturn(dto2);

        Set<UserResponseDTO> result =
                service.getAllUserFollowing(user.getUuid());

        assertThat(result).containsExactlyInAnyOrder(dto1, dto2);
    }

    @Test
    void shouldReturnEmptyFollowing() {

        User user = new User();
        user.setUuid(UUID.randomUUID());

        when(repository.findById(user.getUuid()))
                .thenReturn(Optional.of(user));

        Set<UserResponseDTO> result =
                service.getAllUserFollowing(user.getUuid());

        assertThat(result).isEmpty();

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectGetFollowingUserNotFound() {

        UUID uuid = UUID.randomUUID();

        when(repository.findById(uuid))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.getAllUserFollowing(uuid)
        ).isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectUnauthenticatedUser() {

        UUID uuid = UUID.randomUUID();

        SecurityContextHolder.clearContext();

        assertThatThrownBy(() ->
                service.updatePassword(
                        uuid,
                        "Password0928$",
                        "NewPassword123#"
                )
        ).isInstanceOf(AccessDeniedException.class)
                .hasMessage("Acesso negado");

        verifyNoInteractions(repository, passwordEncoder);
    }

    @Test
    void shouldReturnFollowStatus() {

        UUID userID = UUID.randomUUID();
        UUID followingID = UUID.randomUUID();
        UUID requestedID = UUID.randomUUID();

        authenticateForFollowStatus(userID);

        User user = new User();
        user.setUuid(userID);

        User following = new User();
        following.setUuid(followingID);

        User requested = new User();
        requested.setUuid(requestedID);

        user.getFollowing().add(following);

        FollowRequest request = FollowRequest.builder()
                .requester(user)
                .recipient(requested)
                .build();

        when(repository.findById(userID))
                .thenReturn(Optional.of(user));

        when(followRequestRepository.findAllByRequester_Uuid(userID))
                .thenReturn(List.of(request));

        FollowStatusDTO result = service.getFollowStatus(userID);

        assertThat(result.following())
                .containsExactly(followingID);

        assertThat(result.requested())
                .containsExactly(requestedID);

        verify(repository).findById(userID);

        verify(followRequestRepository)
                .findAllByRequester_Uuid(userID);
    }

    @Test
    void shouldReturnEmptyFollowStatus() {

        UUID userID = UUID.randomUUID();

        authenticateForFollowStatus(userID);

        User user = new User();
        user.setUuid(userID);

        when(repository.findById(userID))
                .thenReturn(Optional.of(user));

        when(followRequestRepository.findAllByRequester_Uuid(userID))
                .thenReturn(List.of());

        FollowStatusDTO result = service.getFollowStatus(userID);

        assertThat(result.following()).isEmpty();
        assertThat(result.requested()).isEmpty();
    }

    @Test
    void shouldThrowWhenFollowStatusUserDoesNotExist() {

        UUID userID = UUID.randomUUID();

        authenticateForFollowStatus(userID);

        when(repository.findById(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getFollowStatus(userID))
                .isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(followRequestRepository);
    }

    @Test
    void shouldRejectFollowStatusFromAnotherUser() {

        UUID authenticatedID = UUID.randomUUID();
        UUID anotherUserID = UUID.randomUUID();

        authenticateForFollowStatus(authenticatedID);

        assertThatThrownBy(() -> service.getFollowStatus(anotherUserID))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(repository, followRequestRepository);
    }

    @Test
    void shouldSearchUsersAndPreserveResultsOrder() {

        UUID userID = UUID.randomUUID();

        authenticateForFollowStatus(userID);

        User requester = new User();
        requester.setUuid(userID);

        User firstUser = new User();
        firstUser.setUuid(UUID.randomUUID());

        User secondUser = new User();
        secondUser.setUuid(UUID.randomUUID());

        UserResponseDTO firstDTO = mock(UserResponseDTO.class);
        UserResponseDTO secondDTO = mock(UserResponseDTO.class);

        when(repository.findById(userID))
                .thenReturn(Optional.of(requester));

        when(repository.findUserByNameOrUsername(
                eq(userID),
                eq("gabriel"),
                any(Limit.class)
        )).thenReturn(List.of(firstUser, secondUser));

        when(mapper.toDTO(firstUser)).thenReturn(firstDTO);
        when(mapper.toDTO(secondUser)).thenReturn(secondDTO);

        List<UserResponseDTO> result =
                service.searchUsers(userID, "gabriel");

        assertThat(result).containsExactly(firstDTO, secondDTO);

        verify(repository).findUserByNameOrUsername(
                eq(userID),
                eq("gabriel"),
                argThat(limit ->
                        limit.isLimited() && limit.max() == 20
                )
        );

        verify(mapper).toDTO(firstUser);
        verify(mapper).toDTO(secondUser);
    }

    @Test
    void shouldTrimSearchQueryAndAcceptTwoCharacters() {

        UUID userID = UUID.randomUUID();

        authenticateForFollowStatus(userID);

        User requester = new User();
        requester.setUuid(userID);

        User target = new User();
        target.setUuid(UUID.randomUUID());

        UserResponseDTO expectedDTO = mock(UserResponseDTO.class);

        when(repository.findById(userID))
                .thenReturn(Optional.of(requester));

        when(repository.findUserByNameOrUsername(
                eq(userID),
                eq("ga"),
                any(Limit.class)
        )).thenReturn(List.of(target));

        when(mapper.toDTO(target)).thenReturn(expectedDTO);

        List<UserResponseDTO> result =
                service.searchUsers(userID, "  ga  ");

        assertThat(result).containsExactly(expectedDTO);

        verify(repository).findUserByNameOrUsername(
                eq(userID),
                eq("ga"),
                any(Limit.class)
        );
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "g", " g "})
    void shouldReturnEmptyListWhenSearchQueryIsInvalid(String query) {

        UUID userID = UUID.randomUUID();

        authenticateForFollowStatus(userID);

        User requester = new User();
        requester.setUuid(userID);

        when(repository.findById(userID))
                .thenReturn(Optional.of(requester));

        List<UserResponseDTO> result =
                service.searchUsers(userID, query);

        assertThat(result).isEmpty();

        verify(repository).findById(userID);
        verifyNoMoreInteractions(repository);
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldReturnEmptyListWhenNoUsersMatchQuery() {

        UUID userID = UUID.randomUUID();

        authenticateForFollowStatus(userID);

        User requester = new User();
        requester.setUuid(userID);

        when(repository.findById(userID))
                .thenReturn(Optional.of(requester));

        when(repository.findUserByNameOrUsername(
                eq(userID),
                eq("inexistente"),
                any(Limit.class)
        )).thenReturn(List.of());

        List<UserResponseDTO> result =
                service.searchUsers(userID, "inexistente");

        assertThat(result).isEmpty();

        verifyNoInteractions(mapper);
    }

    @Test
    void shouldThrowWhenSearchRequesterDoesNotExist() {

        UUID userID = UUID.randomUUID();

        authenticateForFollowStatus(userID);

        when(repository.findById(userID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                service.searchUsers(userID, "gabriel")
        ).isInstanceOf(UserNotFoundException.class);

        verify(repository).findById(userID);
        verifyNoMoreInteractions(repository);
        verifyNoInteractions(mapper);
    }
}
