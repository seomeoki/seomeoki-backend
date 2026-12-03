package com.seomeoki.file;

import static org.assertj.core.api.Assertions.assertThat;

import com.seomeoki.IntegrationTest;
import com.seomeoki.file.dto.PresignRequest;
import com.seomeoki.file.service.FileService;
import com.seomeoki.user.repository.UserRepository;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.images.builder.Transferable;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Testcontainers
class ImageStorageIntegrationTest extends IntegrationTest {
    private static final String POLICY = """
            {"identities":[
              {"name":"setup","credentials":[{"accessKey":"setup","secretKey":"setup-secret"}],"actions":["Admin","Write","Read","List"]},
              {"name":"app","credentials":[{"accessKey":"app","secretKey":"app-secret"}],"actions":["Read:seomeoki","Write:seomeoki"]},
              {"name":"anonymous","actions":["Read:seomeoki"]}]}
            """;

    @Container
    static final GenericContainer<?> storage = new GenericContainer<>("chrislusf/seaweedfs:4.56")
            .withCopyToContainer(Transferable.of(POLICY), "/tmp/image-iam.json")
            .withCommand("server", "-dir=/data", "-master.volumeSizeLimitMB=256", "-volume.max=8", "-s3", "-s3.port=8333", "-s3.config=/tmp/image-iam.json")
            .withExposedPorts(8333)
            .waitingFor(Wait.forListeningPort());

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry properties) {
        properties.add("app.storage.internal-endpoint", ImageStorageIntegrationTest::endpoint);
        properties.add("app.storage.access-key", () -> "app");
        properties.add("app.storage.secret-key", () -> "app-secret");
    }

    private static String endpoint() {
        return "http://" + storage.getHost() + ":" + storage.getMappedPort(8333);
    }

    @Autowired FileService files;
    @Autowired UserRepository users;
    @Autowired S3Client appStorage;

    @Test
    void restrictedAppStoresAndReadsValidatedImage() throws Exception {
        try (var setup = S3Client.builder().endpointOverride(URI.create(endpoint())).region(Region.US_EAST_1)
                .forcePathStyle(true).credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create("setup", "setup-secret"))).build()) {
            setup.createBucket(b -> b.bucket("seomeoki"));
        }
        long owner = users.save(onboardedMember()).getId();
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "PNG", out);
        byte[] bytes = out.toByteArray();
        var ticket = files.presignImage(owner, new PresignRequest("image/png", (long) bytes.length));
        UUID id = UUID.fromString(ticket.uploadUrl().substring(ticket.uploadUrl().lastIndexOf('/') + 1));
        files.upload(owner, id, "image/png", new ByteArrayInputStream(bytes));
        assertThat(files.ownsUploadedImage(owner, ticket.fileUrl())).isTrue();
        var object = appStorage.getObjectAsBytes(b -> b.bucket("seomeoki").key("images/" + owner + "/" + id + ".png"));
        assertThat(object.asByteArray()).isEqualTo(bytes);
    }
}
