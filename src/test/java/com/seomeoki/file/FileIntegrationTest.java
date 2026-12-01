package com.seomeoki.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.file.service.FileService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

class FileIntegrationTest extends IntegrationTest {

    @Autowired
    org.springframework.test.web.servlet.MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    FileService fileService;

    @Test
    void presignsImageUploadForMember() throws Exception {
        Long id = userRepository.save(User.newMember()).getId();
        String res = mvc.perform(post("/api/v1/files/presign").with(login(id)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contentType\":\"image/png\",\"size\":1024}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.method").value("PUT"))
                .andExpect(jsonPath("$.headers['Content-Type']").value("image/png"))
                .andReturn().getResponse().getContentAsString();
        String uploadUrl = JsonPath.read(res, "$.uploadUrl");
        String fileUrl = JsonPath.read(res, "$.fileUrl");
        assertThat(uploadUrl).startsWith("http://localhost:8333/seomeoki/images/" + id + "/")
                .contains("X-Amz-Signature=").contains("content-length");
        assertThat(fileUrl).endsWith(".png");
        assertThat(fileService.isStoredImage(fileUrl)).isTrue();
        assertThat(fileService.isStoredImage("https://evil.example/images/a.png")).isFalse();
    }

    @Test
    void rejectsWrongTypeSizeAndVisitor() throws Exception {
        Long id = userRepository.save(User.newMember()).getId();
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
