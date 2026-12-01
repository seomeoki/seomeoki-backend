package com.seomeoki.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.notification.service.NotificationService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserStatus;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class NotificationIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    NotificationService notificationService;

    @Autowired
    UserRepository userRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void selfReactionMakesNoNotification() {
        Long me = newUser(null);
        notificationService.notify(me, NotificationType.LIKE, me, NotificationTargetType.POST, 1L);
        assertThat(notificationService.unreadCount(me)).isZero();
    }

    @Test
    void sameReactionKeepsOneRowAndComesBackUnreadOnTop() throws Exception {
        Long owner = newUser(null);
        Long fan = newUser(null);
        Long other = newUser(null);
        notificationService.notify(owner, NotificationType.LIKE, fan, NotificationTargetType.POST, 10L);
        notificationService.notify(owner, NotificationType.COMMENT, other, NotificationTargetType.POST, 10L);
        notificationService.read(owner, null);

        notificationService.notify(owner, NotificationType.LIKE, fan, NotificationTargetType.POST, 10L);

        assertThat(notificationService.unreadCount(owner)).isEqualTo(1);
        mvc.perform(get("/api/v1/notifications").with(login(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].type").value("LIKE"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].actor.id").value(fan))
                .andExpect(jsonPath("$.items[0].actor.withdrawn").value(false))
                .andExpect(jsonPath("$.items[1].read").value(true));
    }

    @Test
    void systemNotificationWithoutActorIsDeduplicated() throws Exception {
        Long owner = newUser(null);
        notificationService.notify(owner, NotificationType.RECHECK_REQUEST, null, NotificationTargetType.POST, 5L);
        notificationService.notify(owner, NotificationType.RECHECK_REQUEST, null, NotificationTargetType.POST, 5L);
        mvc.perform(get("/api/v1/notifications").with(login(owner)))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].actor").doesNotExist());
    }

    @Test
    void mentionsNotifyRealActiveUsersExceptSelf() {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Long writer = newUser("w" + suffix);
        Long target = newUser("t" + suffix);
        Long gone = newUser("g" + suffix);
        jdbc.update("update users set status = ? where id = ?", UserStatus.WITHDRAWN.name(), gone);

        notificationService.notifyMentions("@t" + suffix + " @w" + suffix + " @g" + suffix + " @없는사람" + suffix,
                writer, NotificationTargetType.POST, 3L);

        assertThat(notificationService.unreadCount(target)).isEqualTo(1);
        assertThat(notificationService.unreadCount(writer)).isZero();
        assertThat(notificationService.unreadCount(gone)).isZero();
    }

    @Test
    void withdrawnActorIsAnonymous() throws Exception {
        Long owner = newUser(null);
        Long actor = newUser("x" + UUID.randomUUID().toString().substring(0, 6));
        notificationService.notify(owner, NotificationType.COMMENT, actor, NotificationTargetType.POST, 1L);
        jdbc.update("update users set status = 'WITHDRAWN', nickname = null where id = ?", actor);
        mvc.perform(get("/api/v1/notifications").with(login(owner)))
                .andExpect(jsonPath("$.items[0].actor.withdrawn").value(true))
                .andExpect(jsonPath("$.items[0].actor.id").doesNotExist());
    }

    @Test
    void cursorPaging() throws Exception {
        Long owner = newUser(null);
        Long actor = newUser(null);
        for (long i = 1; i <= 3; i++) {
            notificationService.notify(owner, NotificationType.LIKE, actor, NotificationTargetType.POST, i);
        }
        String body = mvc.perform(get("/api/v1/notifications").param("size", "2").with(login(owner)))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].targetId").value(3))
                .andReturn().getResponse().getContentAsString();
        String cursor = com.jayway.jsonpath.JsonPath.read(body, "$.nextCursor");
        mvc.perform(get("/api/v1/notifications").param("size", "2").param("cursor", cursor).with(login(owner)))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].targetId").value(1))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    void readSelectedOnlyTouchesOwnNotifications() throws Exception {
        Long owner = newUser(null);
        Long stranger = newUser(null);
        Long actor = newUser(null);
        notificationService.notify(owner, NotificationType.LIKE, actor, NotificationTargetType.POST, 1L);
        notificationService.notify(owner, NotificationType.LIKE, actor, NotificationTargetType.POST, 2L);
        notificationService.notify(stranger, NotificationType.LIKE, actor, NotificationTargetType.POST, 1L);
        List<Long> ownerIds = jdbc.queryForList(
                "select id from notifications where recipient_id = ? order by id", Long.class, owner);
        Long strangerId = jdbc.queryForObject(
                "select id from notifications where recipient_id = ?", Long.class, stranger);

        mvc.perform(post("/api/v1/notifications/read").with(login(owner)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[" + ownerIds.get(0) + "," + strangerId + "]}"))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/notifications/unread-count").with(login(owner)))
                .andExpect(jsonPath("$.count").value(1));
        assertThat(notificationService.unreadCount(stranger)).isEqualTo(1);

        mvc.perform(post("/api/v1/notifications/read").with(login(owner)).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(notificationService.unreadCount(owner)).isZero();
    }

    @Test
    void notificationsNeedLogin() throws Exception {
        mvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/notifications/unread-count")).andExpect(status().isUnauthorized());
    }

    @Test
    void sizeIsLimited() throws Exception {
        Long owner = newUser(null);
        mvc.perform(get("/api/v1/notifications").param("size", "51").with(login(owner)))
                .andExpect(status().isBadRequest());
    }

    private Long newUser(String nickname) {
        Long id = userRepository.save(User.newMember()).getId();
        if (nickname != null) {
            jdbc.update("update users set nickname = ? where id = ?", nickname, id);
        }
        return id;
    }

    private RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
