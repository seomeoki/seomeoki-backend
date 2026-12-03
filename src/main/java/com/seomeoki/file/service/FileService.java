package com.seomeoki.file.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.file.config.StorageProperties;
import com.seomeoki.file.dto.PresignRequest;
import com.seomeoki.file.dto.PresignResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

@Service
@RequiredArgsConstructor
public class FileService {

    public static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;
    private static final Duration EXPIRES_IN = Duration.ofMinutes(10);
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/png", "png", "image/jpeg", "jpg", "image/webp", "webp", "image/gif", "gif");

    private static final Pattern FILE_NAME = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg|webp|gif)");

    private final S3Presigner presigner;
    private final S3Client storage;
    private final StorageProperties props;

    // 형식과 크기를 서명에 넣어 다른 형식이나 크기로는 올리지 못하게 한다
    public PresignResponse presignImage(Long userId, PresignRequest req) {
        String ext = EXTENSIONS.get(req.contentType());
        if (ext == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_IMAGE_TYPE",
                    "PNG, JPEG, WebP, GIF 이미지만 올릴 수 있습니다");
        }
        if (req.size() > MAX_IMAGE_SIZE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "IMAGE_TOO_LARGE", "이미지는 5MB까지 올릴 수 있습니다");
        }
        String key = "images/" + userId + "/" + UUID.randomUUID() + "." + ext;
        PresignedPutObjectRequest signed = presigner.presignPutObject(b -> b
                .signatureDuration(EXPIRES_IN)
                .putObjectRequest(PutObjectRequest.builder()
                        .bucket(props.bucket())
                        .key(key)
                        .contentType(req.contentType())
                        .contentLength(req.size())
                        .build()));
        return new PresignResponse(signed.url().toString(), "PUT", Map.of("Content-Type", req.contentType()),
                props.publicUrl() + "/" + key, signed.expiration());
    }

    public boolean ownsUploadedImage(Long userId, String url) {
        String directory = "images/" + userId + "/";
        String prefix = props.publicUrl() + "/" + directory;
        if (url == null || !url.startsWith(prefix)) {
            return false;
        }
        String name = url.substring(prefix.length());
        if (!FILE_NAME.matcher(name).matches()) {
            return false;
        }
        try {
            storage.headObject(HeadObjectRequest.builder().bucket(props.bucket()).key(directory + name).build());
            return true;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw storageUnavailable();
        } catch (SdkException e) {
            throw storageUnavailable();
        }
    }

    private static ApiException storageUnavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE",
                "이미지 저장소에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요");
    }
}
