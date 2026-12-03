package com.seomeoki.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.file.dto.PresignRequest;
import com.seomeoki.file.service.FileService;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;

class FileIntegrationTest extends IntegrationTest {

    @Autowired
    org.springframework.test.web.servlet.MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    FileService fileService;

    @MockitoBean
    S3Client storage;

    @Test
    void presignsImageUploadForMember() throws Exception {
        Long id = userRepository.save(onboardedMember()).getId();
        String res = mvc.perform(post("/api/v1/files/presign").with(login(id)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contentType\":\"image/png\",\"size\":1024}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.method").value("PUT"))
                .andExpect(jsonPath("$.headers['Content-Type']").value("image/png"))
                .andReturn().getResponse().getContentAsString();
        String uploadUrl = JsonPath.read(res, "$.uploadUrl");
        String fileUrl = JsonPath.read(res, "$.fileUrl");
        assertThat(uploadUrl).startsWith("/api/v1/files/uploads/");
        assertThat(fileUrl).endsWith(".png");
        String name = fileUrl.substring(fileUrl.lastIndexOf('/') + 1);
        HeadObjectRequest object = HeadObjectRequest.builder().bucket("seomeoki")
                .key("images/" + id + "/" + name).build();
        when(storage.headObject(object)).thenThrow(S3Exception.builder().statusCode(404).build())
                .thenReturn(HeadObjectResponse.builder().build());
        assertThat(fileService.ownsUploadedImage(id, fileUrl)).isFalse();
        assertThat(fileService.ownsUploadedImage(id, fileUrl)).isTrue();
        assertThat(fileService.ownsUploadedImage(id, "https://example.com/images/a.png")).isFalse();
    }

    @Test
    void uploadRequiresOwnerCsrfAndDecodableImage() throws Exception {
        long owner = userRepository.save(onboardedMember()).getId();
        long other = userRepository.save(onboardedMember()).getId();
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2, 2,
                java.awt.image.BufferedImage.TYPE_INT_RGB), "PNG", out);
        byte[] image = out.toByteArray();
        var ticket = fileService.presignImage(owner, new PresignRequest("image/png", (long) image.length));
        mvc.perform(put(ticket.uploadUrl()).with(login(owner)).contentType("image/png").content(image))
                .andExpect(status().isForbidden());
        mvc.perform(put(ticket.uploadUrl()).with(csrf()).contentType("image/png").content(image))
                .andExpect(status().isUnauthorized());
        mvc.perform(put(ticket.uploadUrl()).with(login(other)).with(csrf()).contentType("image/png").content(image))
                .andExpect(status().isNotFound());
        mvc.perform(put(ticket.uploadUrl()).with(login(owner)).with(csrf()).contentType("image/png").content(new byte[image.length]))
                .andExpect(status().isBadRequest());
        mvc.perform(put(ticket.uploadUrl()).with(login(owner)).with(csrf()).contentType("image/png").content(image))
                .andExpect(status().isNoContent());
        mvc.perform(put(ticket.uploadUrl()).with(login(owner)).with(csrf()).contentType("image/png").content(image))
                .andExpect(status().isNotFound());
    }

    @Test
    void postAndTriedOnlyAttachTheWritersUploadedImage() throws Exception {
        Long author = userRepository.save(onboardedMember()).getId();
        Long member = userRepository.save(onboardedMember()).getId();
        String ownImage = fileService.presignImage(author, new PresignRequest("image/png", 1024L)).fileUrl();
        String memberImage = fileService.presignImage(member, new PresignRequest("image/png", 1024L)).fileUrl();
        when(storage.headObject(any(HeadObjectRequest.class))).thenReturn(HeadObjectResponse.builder().build());
        String recipe = """
                {"type":"RECIPE","title":"사진","topicId":1,"tools":[{"toolId":1,"modelName":"검증"}],"imageUrls":["%s"],
                 "recipe":{"summary":"요약","difficulty":"BEGINNER","prompt":"입력","resultText":"출력"}}
                """;
        mvc.perform(json(post("/api/v1/posts"), author, recipe.formatted(memberImage)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IMAGE_URL"));
        String created = mvc.perform(json(post("/api/v1/posts"), author, recipe.formatted(ownImage)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Number postId = JsonPath.read(created, "$.id");
        mvc.perform(json(patch("/api/v1/posts/{id}", postId), author,
                        "{\"imageUrls\":[\"" + memberImage + "\"]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IMAGE_URL"));

        String tried = "{\"success\":true,\"imageUrl\":\"%s\"}";
        mvc.perform(json(post("/api/v1/posts/{id}/tried", postId), member, tried.formatted(ownImage)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IMAGE_URL"));
        String saved = mvc.perform(json(post("/api/v1/posts/{id}/tried", postId), member, tried.formatted(memberImage)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Number triedId = JsonPath.read(saved, "$.id");
        mvc.perform(json(patch("/api/v1/tried/{id}", triedId), member, tried.formatted(ownImage)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IMAGE_URL"));
        mvc.perform(json(patch("/api/v1/tried/{id}", triedId), member, tried.formatted(memberImage)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.imageUrl").value(memberImage));
    }

    @Test
    void storageFailureReturnsUnavailableAndCanBeRetried() throws Exception {
        Long author = userRepository.save(onboardedMember()).getId();
        String image = fileService.presignImage(author, new PresignRequest("image/png", 1024L)).fileUrl();
        String story = "{\"type\":\"STORY\",\"body\":\"사진\",\"imageUrls\":[\"" + image + "\"]}";
        when(storage.headObject(any(HeadObjectRequest.class))).thenThrow(S3Exception.builder().statusCode(503).build())
                .thenReturn(HeadObjectResponse.builder().build());
        mvc.perform(json(post("/api/v1/posts"), author, story))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("STORAGE_UNAVAILABLE"));
        mvc.perform(json(post("/api/v1/posts"), author, story))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.imageUrls[0]").value(image));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, Long user, String body) {
        return request.with(login(user)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void rejectsWrongTypeSizeAndVisitor() throws Exception {
        Long id = userRepository.save(onboardedMember()).getId();
        mvc.perform(post("/api/v1/files/presign").with(login(id)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contentType\":\"image/svg+xml\",\"size\":10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_IMAGE_TYPE"));
        mvc.perform(post("/api/v1/files/presign").with(login(id)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentType\":\"image/jpeg\",\"size\":" + (5 * 1024 * 1024 + 1) + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_TOO_LARGE"));
        mvc.perform(post("/api/v1/files/presign").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contentType\":\"image/png\",\"size\":10}"))
                .andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
