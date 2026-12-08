package com.seomeoki.file.service;

import com.seomeoki.file.config.StorageProperties;
import java.util.Arrays;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Object;

// 이미 올라간 이미지의 메타데이터를 정리하는 일회성 도구. 평소에는 만들어지지 않는다
// app.image-cleanup.mode=check 는 대상만 세고, write 일 때만 정리한 파일로 덮어쓴 뒤 앱을 끝낸다
@Component
@ConditionalOnProperty("app.image-cleanup.mode")
@RequiredArgsConstructor
public class ImageMetadataCleanup implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ImageMetadataCleanup.class);

    private final S3Client storage;
    private final StorageProperties props;
    private final ApplicationContext context;

    public record Result(int scanned, int withMetadata, int rewritten, int failed) {}

    @Override
    public void run(ApplicationArguments args) {
        String mode = context.getEnvironment().getProperty("app.image-cleanup.mode", "").toLowerCase(Locale.ROOT);
        if (!mode.equals("check") && !mode.equals("write")) {
            log.error("app.image-cleanup.mode는 check 또는 write만 됩니다: {}", mode);
            System.exit(SpringApplication.exit(context, () -> 2));
        }
        Result result = clean(mode.equals("write"));
        log.info("이미지 메타데이터 정리 결과 mode={} scanned={} withMetadata={} rewritten={} failed={}",
                mode, result.scanned(), result.withMetadata(), result.rewritten(), result.failed());
        System.exit(SpringApplication.exit(context, () -> result.failed() == 0 ? 0 : 1));
    }

    public Result clean(boolean write) {
        int scanned = 0;
        int dirty = 0;
        int rewritten = 0;
        int failed = 0;
        var pages = storage.listObjectsV2Paginator(ListObjectsV2Request.builder()
                .bucket(props.bucket()).prefix("images/").build());
        for (S3Object object : pages.contents()) {
            String key = object.key();
            String ext = key.substring(key.lastIndexOf('.') + 1);
            String type = switch (ext) {
                case "jpg" -> "image/jpeg";
                case "png" -> "image/png";
                case "webp" -> "image/webp";
                case "gif" -> "image/gif";
                default -> null;
            };
            if (type == null) {
                continue;
            }
            scanned++;
            try {
                byte[] original = storage.getObjectAsBytes(GetObjectRequest.builder()
                        .bucket(props.bucket()).key(key).build()).asByteArray();
                byte[] cleaned = ImageMetadata.strip(original, ext);
                if (Arrays.equals(original, cleaned)) {
                    continue;
                }
                dirty++;
                log.info("메타데이터 있음 {} {}바이트에서 {}바이트", key, original.length, cleaned.length);
                if (write) {
                    ImageContent.validate(cleaned, ext);
                    storage.putObject(PutObjectRequest.builder().bucket(props.bucket()).key(key).contentType(type)
                            .build(), RequestBody.fromBytes(cleaned));
                    rewritten++;
                }
            } catch (RuntimeException e) {
                failed++;
                log.warn("정리하지 못함 {}: {}", key, e.getMessage());
            }
        }
        return new Result(scanned, dirty, rewritten, failed);
    }
}
