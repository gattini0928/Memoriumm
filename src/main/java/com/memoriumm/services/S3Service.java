package com.memoriumm.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.io.IOException;
import java.time.Duration;
import java.util.UUID;

@Service
public class S3Service {

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final String bucket;

    public S3Service(
            S3Client s3Client,
            S3Presigner s3Presigner,
            @Value("${AWS_S3_BUCKET}") String bucket
    ) {
        this.s3Client = s3Client;
        this.s3Presigner = s3Presigner;
        this.bucket = bucket;
    }

    public String generatePresignedUrl(String key) {

        if (key == null || key.isBlank()) {
            return null;
        }

        GetObjectRequest request = GetObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .build();

        GetObjectPresignRequest presignRequest =
                GetObjectPresignRequest.builder()
                        .signatureDuration(Duration.ofMinutes(15))
                        .getObjectRequest(request)
                        .build();

        return s3Presigner.presignGetObject(presignRequest)
                .url()
                .toString();
    }

    public String uploadProfilePicture(MultipartFile photo) {
        return uploadPicture(photo, "profiles");
    }

    public String uploadMemoryPicture(MultipartFile photo) {
        return uploadPicture(photo, "memories");
    }

    private String uploadPicture(MultipartFile photo, String folder) {

        if (photo == null || photo.isEmpty()) {
            throw new IllegalArgumentException("Imagem vazia");
        }

        if (photo.getSize() > 5 * 1024 * 1024) {
            throw new IllegalArgumentException("Imagem maior que 5 MB");
        }

        String contentType = photo.getContentType();

        if (contentType == null) {
            throw new IllegalArgumentException("Formato inválido");
        }

        String extension = switch (contentType) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> throw new IllegalArgumentException("Formato inválido");
        };

        String key = folder + "/" + UUID.randomUUID() + extension;

        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .contentType(contentType)
                .build();

        try {
            s3Client.putObject(
                    request,
                    RequestBody.fromBytes(photo.getBytes())
            );

            return key;

        } catch (IOException e) {
            throw new IllegalStateException("Erro ao enviar imagem", e);
        }
    }

    public void deletePicture(String key) {

        DeleteObjectRequest request = DeleteObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .build();

        s3Client.deleteObject(request);
    }
}