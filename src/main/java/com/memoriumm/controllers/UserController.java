package com.memoriumm.controllers;

import com.memoriumm.dtos.*;
import com.memoriumm.services.UserService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/users")
public class UserController {

    private static final int PAGE_SIZE = 20;

    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    private static Pageable fixedPage(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), PAGE_SIZE);
    }

    @PostMapping("/auth/signup")
    public ResponseEntity<UserResponseDTO> signup(
            @Valid
            @RequestBody CreateUserDTO dto
    ) {
        UserResponseDTO userDTO = service.create(
                dto.name(),
                dto.email(),
                dto.username(),
                dto.password(),
                dto.privacy()
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(userDTO);
    }

    @PostMapping("/auth/login")
    public ResponseEntity<LoginResponseDTO> login(@RequestBody LoginRequestDTO request) {
        LoginResponseDTO response = service.login(
                request.login(),
                request.password()
        );
        return ResponseEntity.status(HttpStatus.OK).body(response);
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponseDTO> profile(
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID id = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));

        return ResponseEntity.ok(service.findUserById(id));
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserResponseDTO> userProfile(@PathVariable UUID id) {
        return ResponseEntity.status(HttpStatus.OK).body(service.findUserById(id));
    }

    @GetMapping("/search")
    public ResponseEntity<Page<UserResponseDTO>> searchProfile(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam String query,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ) {
        UUID id = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        return ResponseEntity.status(HttpStatus.OK)
                .body(service.searchUsers(id, query, fixedPage(pageable)));
    }

    @PatchMapping("/me")
    public ResponseEntity<UserResponseDTO> updateProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateProfileDTO updateProfileDTO
    ) {
        UUID id = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        UserResponseDTO user = service.updateProfile(id, updateProfileDTO);

        return ResponseEntity.ok(user);
    }

    @PutMapping("/me/password")
    public ResponseEntity<Void> updatePassword(
            @AuthenticationPrincipal Jwt jwt,
            @Valid
            @RequestBody UpdatePasswordDTO request
    ) {
        UUID id = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        service.updatePassword(
                id,
                request.currentPassword(),
                request.newPassword()
        );

        return ResponseEntity.noContent().build();
    }

    @PutMapping("/me/profile-picture")
    public ResponseEntity<Void> updateProfilePicture(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam("photo") MultipartFile photo
    ) {
        UUID id = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        service.updateProfilePicture(id, photo);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/follow")
    public ResponseEntity<Void> follow(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID followerID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        service.followUser(followerID, id);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/unfollow")
    public ResponseEntity<Void> unfollow(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID followerID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        service.unfollowUser(followerID, id);

        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me/follow-requests")
    public ResponseEntity<Page<FollowRequestDTO>> getAllFollowRequests(
            @AuthenticationPrincipal Jwt jwt,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ) {
        UUID userId = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        return ResponseEntity.ok(
                service.getAllFollowRequests(userId, fixedPage(pageable))
        );
    }

    @GetMapping("/me/follow-status")
    public ResponseEntity<FollowStatusDTO> getFollowStatus(
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID userID = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        return ResponseEntity.ok(
                service.getFollowStatus(userID)
        );
    }

    @PostMapping("/me/follow-requests/{requestId}/accept")
    public ResponseEntity<Void> acceptFollowRequest(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID requestId
    ) {
        UUID userId = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        service.acceptFollowRequest(userId, requestId);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/me/follow-requests/{requestId}/reject")
    public ResponseEntity<Void> rejectFollowRequest(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID requestId
    ) {
        UUID userId = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        service.rejectFollowRequest(userId, requestId);

        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/followers")
    public ResponseEntity<Page<UserResponseDTO>> getAllUserFollowers(
            @PathVariable UUID id,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ) {
        Page<UserResponseDTO> followers =
                service.getAllUserFollowers(id, fixedPage(pageable));

        return ResponseEntity.ok(followers);
    }

    @GetMapping("/{id}/following")
    public ResponseEntity<Page<UserResponseDTO>> getAllUserFollowing(
            @PathVariable UUID id,
            @PageableDefault(size = PAGE_SIZE) Pageable pageable
    ) {
        Page<UserResponseDTO> following =
                service.getAllUserFollowing(id, fixedPage(pageable));

        return ResponseEntity.ok(following);
    }

    @PostMapping("/auth/verify-email")
    public ResponseEntity<Void> verifyEmail(
            @Valid @RequestBody EmailTokenRequestDTO dto
    ) {
        service.verifyEmail(dto.token());

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/auth/resend-verification")
    public ResponseEntity<Void> resendVerification(
            @Valid @RequestBody EmailRequestDTO dto
    ) {
        service.sendVerificationEmail(dto.email());

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/auth/forgot-password")
    public ResponseEntity<Void> forgotPassword(
            @Valid @RequestBody EmailRequestDTO dto
    ) {
        service.requestPasswordReset(dto.email());

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/auth/reset-password")
    public ResponseEntity<Void> resetPassword(
            @Valid @RequestBody ResetPasswordDTO dto
    ) {
        service.resetPassword(
                dto.token(),
                dto.newPassword()
        );

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/me/deletion/request")
    public ResponseEntity<Void> requestAccountDeletion(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody DeleteAccountRequestDTO dto
    ) {
        UUID id = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        service.requestAccountDeletion(
                id,
                dto.currentPassword()
        );

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/me/deletion/confirm")
    public ResponseEntity<Void> confirmAccountDeletion(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody EmailTokenRequestDTO dto
    ) {
        UUID id = UUID.fromString(
                Objects.requireNonNull(jwt.getSubject())
        );

        service.confirmAccountDeletion(id, dto.token());

        return ResponseEntity.noContent().build();
    }
}
