package com.seomeoki.post;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

class CommunityPublicationIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository users;

    @Test
    void collectionRequiresExplicitPublication() throws Exception {
        String path = "/api/v1/community/posts";
        Long id = users.save(onboardedMember()).getId();
        var session = authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
        mvc.perform(get(path)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/users/me/agents").with(session)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/agent/me")).andExpect(status().isNotFound());
        mvc.perform(post(path).with(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"board":"FREE","title":"공개 전","body":"본문"}"""))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/posts")).andExpect(status().isOk());
    }
}
