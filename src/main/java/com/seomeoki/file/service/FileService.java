package com.seomeoki.file.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.file.config.StorageProperties;
import com.seomeoki.file.dto.PresignRequest;
import com.seomeoki.file.dto.PresignResponse;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Semaphore;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

@Service
@RequiredArgsConstructor
public class FileService {

    public static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;
    private static final Duration EXPIRES_IN = Duration.ofMinutes(10);
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/png", "png", "image/jpeg", "jpg", "image/webp", "webp", "image/gif", "gif");

    private static final Pattern FILE_NAME = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg|webp|gif)");

    private final JdbcClient jdbc;
    private final Semaphore uploads = new Semaphore(2);
    private final S3Client storage;
    private final StorageProperties props;

    @Transactional
    public PresignResponse presignImage(Long userId, PresignRequest req) {
        String ext = EXTENSIONS.get(req.contentType());
        if (ext == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_IMAGE_TYPE",
                    "PNG, JPEG, WebP, GIF 이미지만 올릴 수 있습니다");
        }
        if (req.size() > MAX_IMAGE_SIZE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "IMAGE_TOO_LARGE", "이미지는 5MB까지 올릴 수 있습니다");
        }
        UUID id = UUID.randomUUID();
        Instant expires = Instant.now().plus(EXPIRES_IN);
        jdbc.sql("""
                insert into image_upload_tickets (id, owner_id, content_type, byte_size, expires_at)
                values (:id, :owner, :type, :size, :expires)
                """).param("id", id).param("owner", userId).param("type", req.contentType())
                .param("size", req.size()).param("expires", Timestamp.from(expires)).update();
        String file = props.publicUrl() + "/images/" + userId + "/" + id + "." + ext;
        return new PresignResponse("/api/v1/files/uploads/" + id, "PUT", Map.of("Content-Type", req.contentType()),
                file, expires);
    }

    private record Ticket(String type, int size) {}

    @Transactional
    public void upload(Long owner, UUID id, String type, InputStream input) {
        if (!uploads.tryAcquire()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "UPLOAD_BUSY", "잠시 뒤 다시 올려 주세요");
        }
        try {
            Ticket ticket = jdbc.sql("""
                    delete from image_upload_tickets where id = :id and owner_id = :owner and expires_at > now()
                    returning content_type, byte_size
                    """).param("id", id).param("owner", owner)
                    .query((row, n) -> new Ticket(row.getString(1), row.getInt(2))).optional()
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "UPLOAD_NOT_FOUND", "업로드 주소를 다시 받아 주세요"));
            if (!ticket.type().equals(type)) {
                throw ImageContent.invalid();
            }
            byte[] data = input.readNBytes(ticket.size() + 1);
            if (data.length != ticket.size()) {
                throw ImageContent.invalid();
            }
            String ext = EXTENSIONS.get(type);
            // 위치와 촬영 정보가 공개되지 않도록 저장 전에 메타데이터를 지우고 결과를 다시 확인한다
            data = ImageMetadata.strip(data, ext);
            ImageContent.validate(data, ext);
            String key = "images/" + owner + "/" + id + "." + ext;
            storage.putObject(PutObjectRequest.builder().bucket(props.bucket()).key(key)
                    .contentType(type).ifNoneMatch("*")
                    .overrideConfiguration(c -> c.apiCallAttemptTimeout(Duration.ofSeconds(15))
                            .apiCallTimeout(Duration.ofSeconds(45)))
                    .build(), RequestBody.fromBytes(data));
        } catch (IOException e) {
            throw ImageContent.invalid();
        } catch (SdkException e) {
            throw storageUnavailable(e);
        } finally {
            uploads.release();
        }
    }

    @Scheduled(fixedDelayString = "10m")
    public void expireUploads() {
        jdbc.sql("delete from image_upload_tickets where expires_at <= now()").update();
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
        // 연결을 저장하는 트랜잭션이 끝날 때까지 보유 기간 정리가 이 이미지를 지우지 못하게 한다
        lockImage(directory + name, true);
        try {
            storage.headObject(HeadObjectRequest.builder().bucket(props.bucket()).key(directory + name).build());
            return true;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw storageUnavailable(e);
        } catch (SdkException e) {
            throw storageUnavailable(e);
        }
    }

    // 이미지 키마다 공유하는 트랜잭션 잠금. 연결하는 쪽은 공유, 지우는 쪽은 배타로 잡는다
    public boolean lockImage(String key, boolean shared) {
        if (shared) {
            jdbc.sql("select pg_advisory_xact_lock_shared(hashtextextended(:key, 0))").param("key", key)
                    .query().singleValue();
            return true;
        }
        return Boolean.TRUE.equals(jdbc.sql("select pg_try_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", key).query(Boolean.class).single());
    }

    private static ApiException storageUnavailable(SdkException cause) {
        ApiException error = new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE",
                "이미지 저장소에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요");
        error.initCause(cause);
        return error;
    }
}
