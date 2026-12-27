package com.memoriumm.services;

import com.memoriumm.dtos.*;
import com.memoriumm.entities.FollowRequest;
import com.memoriumm.entities.User;
import com.memoriumm.enums.EmailTokenType;
import com.memoriumm.enums.PrivacyTypes;
import com.memoriumm.exception.*;
import com.memoriumm.mappers.UserMapper;
import com.memoriumm.repositories.FollowRequestRepository;
import com.memoriumm.repositories.UserRepository;
import com.memoriumm.utils.RequireOwner;
import com.memoriumm.validators.EmailValidator;
import com.memoriumm.validators.NameValidator;
import com.memoriumm.validators.PasswordValidator;
import com.memoriumm.validators.UsernameValidator;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.oauth2.jwt.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.memoriumm.entities.Memory;
import com.memoriumm.repositories.MemoryRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import java.util.*;

@Service
public class UserService {

    private final UserRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper mapper;
    private final S3Service s3Service;
    private final JwtEncoder jwtEncoder;
    private final FollowRequestRepository followRequestRepository;
    private final EmailService emailService;
    private final EmailTokenService emailTokenService;
    @Value("${app.frontend-url}")
    private String frontendUrl;
    private static final Logger logger =
            LoggerFactory.getLogger(UserService.class);
    private final MemoryRepository memoryRepository;

    public UserService(UserRepository repository, PasswordEncoder passwordEncoder,
                       UserMapper mapper, S3Service s3Service, JwtEncoder jwtEncoder,
                       FollowRequestRepository followRequestRepository,
                       EmailService emailService,
                       EmailTokenService emailTokenService,
                       MemoryRepository memoryRepository) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.mapper = mapper;
        this.s3Service = s3Service;
        this.jwtEncoder = jwtEncoder;
        this.followRequestRepository = followRequestRepository;
        this.emailService = emailService;
        this.emailTokenService = emailTokenService;
        this.memoryRepository = memoryRepository;

    }

    @Transactional
    public UserResponseDTO create(String name,
                                  String email,
                                  String username,
                                  String password,
                                  PrivacyTypes privacy) {

        if (repository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException();
        }
        if (repository.existsByUsername(username)) {
            throw new UsernameAlreadyExistsException();
        }

        User user = new User();
        NameValidator.validateName(name);
        user.setName(name);

        EmailValidator.validateEmail(email);
        user.setEmail(email);

        UsernameValidator.validateUsername(username);
        user.setUsername(username);

        PasswordValidator.validatePassword(password);
        user.setPassword(passwordEncoder.encode(password));

        user.setProfilePicture(null);

        user.setPrivacy(
                privacy != null ? privacy : PrivacyTypes.PUBLIC
        );

        User savedUser = repository.save(user);

        sendVerificationEmail(savedUser);

        return mapper.toDTO(savedUser);
    }

    public LoginResponseDTO login(String login, String password) {

        User user = repository.findByEmailOrUsername(login, login)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Credenciais inválidas"
                ));

        if (!passwordEncoder.matches(password, user.getPassword())) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Credenciais inválidas"
            );
        }

        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException();
        }

        Instant now = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(user.getUuid().toString())
                .issuedAt(now)
                .expiresAt(now.plus(1, ChronoUnit.HOURS))
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();

        String accessToken = jwtEncoder.encode(
                JwtEncoderParameters.from(header, claims)
        ).getTokenValue();

        return new LoginResponseDTO(accessToken, "Bearer");
    }

    public UserResponseDTO findUserById(UUID id) {
        User user = repository.findById(id)
                .orElseThrow(UserNotFoundException::new);

        return mapper.toDTO(user);
    }

    @Transactional(readOnly = true)
    public List<UserResponseDTO> searchUsers(UUID id, String query) {

        repository.findById(id)
                .orElseThrow(UserNotFoundException::new);

        if (query == null || query.trim().length() < 2) {
            return List.of();
        }

        List<User> users = repository.findUserByNameOrUsername(
                id,
                query.trim(),
                Limit.of(20)
        );

        List<UserResponseDTO> usersDTO = new ArrayList<>();

        for (User user : users) {
            usersDTO.add(mapper.toDTO(user));
        }

        return usersDTO;
    }

    @Transactional
    public void followUser(UUID followerId, UUID userId) {

        RequireOwner.requireOwner(followerId);

        if (followerId.equals(userId)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Você não pode seguir a si mesmo"
            );
        }

        User user = repository.findById(userId)
                .orElseThrow(UserNotFoundException::new);

        User follower = repository.findById(followerId)
                .orElseThrow(UserNotFoundException::new);

        if (user.getFollowers().contains(follower)) {
            return;
        }

        if (user.getPrivacy() == PrivacyTypes.PRIVATE) {

            if (!followRequestRepository
                    .existsByRequester_UuidAndRecipient_Uuid(
                            followerId, userId
                    )) {

                FollowRequest request = FollowRequest.builder()
                        .requester(follower)
                        .recipient(user)
                        .build();

                followRequestRepository.save(request);
            }

            return;
        }

        followRequestRepository
                .deleteByRequester_UuidAndRecipient_Uuid(
                        followerId, userId
                );

        user.getFollowers().add(follower);
        follower.getFollowing().add(user);
    }

    @Transactional
    public void unfollowUser(UUID followerId, UUID userId) {

        RequireOwner.requireOwner(followerId);

        User user = repository.findById(userId)
                .orElseThrow(UserNotFoundException::new);

        User follower = repository.findById(followerId)
                .orElseThrow(UserNotFoundException::new);

        followRequestRepository
                .deleteByRequester_UuidAndRecipient_Uuid(
                        followerId, userId
                );

        user.getFollowers().remove(follower);
        follower.getFollowing().remove(user);
    }

    @Transactional(readOnly = true)
    public List<FollowRequestDTO> getAllFollowRequests(UUID userId) {

        RequireOwner.requireOwner(userId);

        List<FollowRequestDTO> requests = new ArrayList<>();

        for (FollowRequest request :
                followRequestRepository.findAllByRecipient_Uuid(userId)) {

            requests.add(new FollowRequestDTO(
                    request.getUuid(),
                    mapper.toDTO(request.getRequester()),
                    request.getCreatedAt()
            ));
        }

        return requests;
    }

    @Transactional(readOnly = true)
    public FollowStatusDTO getFollowStatus(UUID userID) {

        RequireOwner.requireOwner(userID);

        User user = repository.findById(userID)
                .orElseThrow(UserNotFoundException::new);

        Set<UUID> following = new HashSet<>();
        Set<UUID> requested = new HashSet<>();

        for (User followed : user.getFollowing()) {
            following.add(followed.getUuid());
        }

        for (FollowRequest request :
                followRequestRepository.findAllByRequester_Uuid(userID)) {

            requested.add(request.getRecipient().getUuid());
        }

        return new FollowStatusDTO(following, requested);
    }

    @Transactional
    public void acceptFollowRequest(UUID userId, UUID requestId) {

        RequireOwner.requireOwner(userId);

        FollowRequest request = followRequestRepository
                .findById(requestId)
                .orElseThrow(FollowRequestNotFoundException::new);

        User recipient = request.getRecipient();
        User requester = request.getRequester();

        RequireOwner.requireOwner(recipient.getUuid());

        recipient.getFollowers().add(requester);
        requester.getFollowing().add(recipient);

        followRequestRepository.delete(request);
    }

    @Transactional
    public void rejectFollowRequest(UUID userId, UUID requestId) {

        RequireOwner.requireOwner(userId);

        FollowRequest request = followRequestRepository
                .findById(requestId)
                .orElseThrow(FollowRequestNotFoundException::new);

        RequireOwner.requireOwner(request.getRecipient().getUuid());

        followRequestRepository.delete(request);
    }

    public Set<UserResponseDTO> getAllUserFollowers(UUID id) {
        User user = repository.findById(id)
                .orElseThrow(UserNotFoundException::new);

        Set<User> userFollowers = user.getFollowers();
        Set<UserResponseDTO> userFollowersDTO = new HashSet<>();

        for (User userFollower : userFollowers) {
            UserResponseDTO userFollowerDTO = mapper.toDTO(userFollower);
            userFollowersDTO.add(userFollowerDTO);
        }

        return userFollowersDTO;
    }

    public Set<UserResponseDTO> getAllUserFollowing(UUID id) {
        User user = repository.findById(id)
                .orElseThrow(UserNotFoundException::new);

        Set<User> userFollowing = user.getFollowing();
        Set<UserResponseDTO> userFollowingDTO = new HashSet<>();

        for (User following : userFollowing) {
            UserResponseDTO followingDTO = mapper.toDTO(following);
            userFollowingDTO.add(followingDTO);
        }

        return userFollowingDTO;
    }

    public UserResponseDTO updateProfile(
            UUID id,
            UpdateProfileDTO dto
    ) {

        RequireOwner.requireOwner(id);
        User user = repository.findById(id)
                .orElseThrow(UserNotFoundException::new);

        if (dto.name() != null) {
            NameValidator.validateName(dto.name());
            user.setName(dto.name());
        }

        if (dto.username() != null
                && !dto.username().equals(user.getUsername())) {

            if (repository.existsByUsername(dto.username())) {
                throw new UsernameAlreadyExistsException();
            }
            UsernameValidator.validateUsername(dto.username());
            user.setUsername(dto.username());
        }

        if (dto.bio() != null) {
            user.setBio(
                    dto.bio().isBlank() ? null : dto.bio().trim()
            );
        }

        if (dto.privacy() != null) {
            user.setPrivacy(dto.privacy());
        }

        User userUpdated = repository.save(user);

        return mapper.toDTO(userUpdated);
    }

    @Transactional
    public void updatePassword(
            UUID id,
            String currentPassword,
            String newPassword
    ) {
        RequireOwner.requireOwner(id);

        User user = repository.findUserForUpdate(id)
                .orElseThrow(UserNotFoundException::new);

        if (!passwordEncoder.matches(
                currentPassword, user.getPassword()
        )) {
            throw new InvalidPasswordException();
        }

        PasswordValidator.validatePassword(newPassword);

        user.setPassword(passwordEncoder.encode(newPassword));

        emailTokenService.invalidateSensitiveTokens(id);

        repository.save(user);

        String email = user.getEmail();
        String name = user.getName();

        sendEmailAfterCommit(() ->
                emailService.sendPasswordChangedEmail(email, name)
        );
    }

    public void updateProfilePicture(UUID id, MultipartFile photo) {

        RequireOwner.requireOwner(id);

        User user = repository.findById(id)
                .orElseThrow(UserNotFoundException::new);

        String newPicture = s3Service.uploadProfilePicture(photo);

        user.setProfilePicture(newPicture);

        repository.save(user);
    }

    @Transactional
    public void verifyEmail(String token) {

        User user = emailTokenService.consumeToken(
                token, EmailTokenType.EMAIL_VERIFICATION
        );

        user.setEmailVerified(true);

        repository.save(user);
    }

    private void sendVerificationEmail(User user) {

        String token = emailTokenService.createToken(
                user,
                EmailTokenType.EMAIL_VERIFICATION
        );

        String actionUrl = frontendUrl + "/verify-email?token=" + token;

        String email = user.getEmail();
        String name = user.getName();

        sendEmailAfterCommit(() ->
                emailService.sendVerificationEmail(email, name, actionUrl)
        );
    }

    @Transactional
    public void sendVerificationEmail(String email) {

        repository.findByEmailOrUsername(email, email)
                .filter(user -> user.getEmail().equals(email))
                .filter(user -> !user.isEmailVerified())
                .ifPresent(this::sendVerificationEmail);
    }

    @Transactional
    public void requestPasswordReset(String email) {

        repository.findByEmailOrUsername(email, email)
                .filter(user -> user.getEmail().equals(email))
                .filter(User::isEmailVerified)
                .ifPresent(user -> {

                    String token = emailTokenService.createToken(
                            user,
                            EmailTokenType.PASSWORD_RESET
                    );

                    String actionUrl = frontendUrl
                            + "/reset-password?token=" + token;

                    String recipient = user.getEmail();
                    String name = user.getName();

                    sendEmailAfterCommit(() ->
                            emailService.sendPasswordResetEmail(
                                    recipient, name, actionUrl
                            )
                    );
                });
    }

    @Transactional
    public void resetPassword(String token, String newPassword) {

        PasswordValidator.validatePassword(newPassword);

        User user = emailTokenService.consumeToken(
                token,
                EmailTokenType.PASSWORD_RESET
        );

        if (!user.isEmailVerified()) {
            throw new InvalidEmailTokenException();
        }

        user.setPassword(passwordEncoder.encode(newPassword));

        emailTokenService.invalidateSensitiveTokens(user.getUuid());

        repository.save(user);

        String email = user.getEmail();
        String name = user.getName();

        sendEmailAfterCommit(() ->
                emailService.sendPasswordChangedEmail(email, name)
        );
    }

    @Transactional
    public void requestAccountDeletion(
            UUID id,
            String currentPassword
    ) {
        RequireOwner.requireOwner(id);

        User user = repository.findUserForUpdate(id)
                .orElseThrow(UserNotFoundException::new);

        if (!passwordEncoder.matches(
                currentPassword, user.getPassword()
        )) {
            throw new InvalidPasswordException();
        }

        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException();
        }

        String token = emailTokenService.createToken(
                user,
                EmailTokenType.ACCOUNT_DELETION
        );

        String actionUrl = frontendUrl
                + "/delete-account?token=" + token;

        String email = user.getEmail();
        String name = user.getName();

        sendEmailAfterCommit(() ->
                emailService.sendAccountDeletionEmail(
                        email, name, actionUrl
                )
        );
    }

    @Transactional
    public void confirmAccountDeletion(UUID id, String token) {

        RequireOwner.requireOwner(id);

        User user = emailTokenService.consumeToken(
                token,
                EmailTokenType.ACCOUNT_DELETION
        );

        if (!user.getUuid().equals(id)) {
            throw new InvalidEmailTokenException();
        }

        String email = user.getEmail();
        String name = user.getName();

        emailTokenService.deleteAllUserTokens(id);

        delete(id);

        sendEmailAfterCommit(() ->
                emailService.sendAccountDeletedEmail(email, name)
        );
    }

    private void sendEmailAfterCommit(Runnable sendEmail) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            sendEmail.run();
                        } catch (RuntimeException ex) {
                            logger.warn(
                                    "Falha ao enviar e-mail: {}",
                                    ex.getClass().getSimpleName()
                            );
                        }
                    }
                }
        );
    }

    private void delete(UUID id) {

        User user = repository.findUserForUpdate(id)
                .orElseThrow(UserNotFoundException::new);

        Set<String> pictures = new HashSet<>();

        if (user.getProfilePicture() != null
                && !user.getProfilePicture().isBlank()) {
            pictures.add(user.getProfilePicture());
        }

        List<Memory> memories =
                memoryRepository.findAllByUser_UuidOrderByCreatedAtDesc(id);

        for (Memory memory : memories) {
            if (memory.getPhoto() != null
                    && !memory.getPhoto().isBlank()) {
                pictures.add(memory.getPhoto());
            }
        }

        memoryRepository.deleteAll(memories);
        memoryRepository.flush();

        repository.delete(user);

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {

                    @Override
                    public void afterCommit() {
                        for (String picture : pictures) {
                            try {
                                s3Service.deletePicture(picture);
                            } catch (RuntimeException ex) {
                                logger.error(
                                        "Falha ao excluir imagem do S3: {}",
                                        picture, ex
                                );
                            }
                        }
                    }
                }
        );
    }
}
