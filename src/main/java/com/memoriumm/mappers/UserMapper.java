package com.memoriumm.mappers;

import com.memoriumm.dtos.UserResponseDTO;
import com.memoriumm.entities.User;
import com.memoriumm.services.S3Service;
import org.springframework.stereotype.Component;

@Component
public class UserMapper {

    private final S3Service s3Service;

    public UserMapper(S3Service s3Service){
        this.s3Service = s3Service;
    }

    public UserResponseDTO toDTO(User user) {
        return new UserResponseDTO(
                user.getUuid(),
                user.getName(),
                user.getUsername(),
                user.getBio(),
                s3Service.generatePresignedUrl(user.getProfilePicture()),
                user.getPrivacy(),
                user.getCreatedAt(),
                user.getFollowers() == null ? 0 : user.getFollowers().size(),
                user.getFollowing() == null ? 0 : user.getFollowing().size()
        );
    }
}
