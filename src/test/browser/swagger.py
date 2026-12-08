import json
import math
import re
import sys
import uuid
from datetime import datetime, timedelta, timezone
from urllib.parse import quote
from zoneinfo import ZoneInfo

from playwright.sync_api import expect, sync_playwright


class Swagger:
    def __init__(self, page, origin):
        self.page = page
        self.origin = origin
        self.docs = origin + "/swagger-ui/index.html"

    def execute(self, method, path, expected_status, *, body=None, post_id=None, request_key=None, agent_name=None):
        self.page.goto(self.docs)
        operation = self.page.locator(
            f'.opblock-{method.lower()}:has(.opblock-summary-path[data-path="{path}"])'
        )
        summary = operation.locator(".opblock-summary-control")
        summary.wait_for()
        if not operation.get_by_role("button", name="Try it out").is_visible():
            summary.click()
        operation.get_by_role("button", name="Try it out").click()
        url = self.origin + path
        if post_id is not None:
            id_field = "postId" if "{postId}" in path else "id"
            operation.locator(f'[data-param-name="{id_field}"] input').fill(str(post_id))
            url = url.replace("{" + id_field + "}", str(post_id))
        if agent_name is not None:
            operation.locator('[data-param-name="name"] input').fill(agent_name)
            url = url.replace("{name}", quote(agent_name, safe=""))
        if request_key is not None:
            operation.locator('[data-param-name="Idempotency-Key"] input').fill(request_key)
        if body is not None:
            operation.locator(".opblock-section-request-body textarea").fill(json.dumps(body, ensure_ascii=False))
        with self.page.expect_response(lambda r: r.url.partition("?")[0] == url and r.request.method == method) as received:
            operation.get_by_role("button", name="Execute", exact=True).click()
        response = received.value
        assert response.status == expected_status, (method, path, response.status)
        payload = response.json() if response.status != 204 else {}
        live = operation.locator(".live-responses-table tbody")
        expect(live.locator(".response-col_status")).to_contain_text(str(expected_status))
        if "code" in payload:
            expect(live).to_contain_text(payload["code"])
        print(f"{method} {path} {response.status}", flush=True)
        return payload

    def login(self):
        self.page.goto(self.origin + "/oauth2/authorization/naver")
        self.page.wait_for_url(self.docs + "**")
        self.execute("PUT", "/api/v1/users/me/onboarding", 200, body={
            "nickname": "검증" + uuid.uuid4().hex[:10], "topicIds": [], "toolIds": [], "agreed": True,
            "termsVersion": "2026-12-08", "ageConfirmed": True
        })


def recipe_links(swagger):
    posts = "/api/v1/posts"
    item = posts + "/{id}"
    form = {"summary": "링크 확인", "difficulty": "BEGINNER", "prompt": "단계별로 설명",
            "steps": ["https://example.com/step"], "resultText": "결과"}
    original = {"type": "RECIPE", "title": "링크 확인", "topicId": 3, "tools": [{"toolId": 2, "modelName": "검증 모델"}],
                "body": "https://example.com/body", "recipe": form}
    excess = dict(original, recipe=dict(form, resultLink="https://example.com/result"))
    assert swagger.execute("POST", posts, 429, body=excess)["code"] == "NEW_MEMBER_LINK_LIMIT"
    post_id = swagger.execute("POST", posts, 201, body=original)["id"]
    for patch in [{"body": "https://example.com/one https://example.com/two"}, {"recipe": excess["recipe"]}]:
        result = swagger.execute("PATCH", item, 429, body=patch, post_id=post_id)
        assert result["code"] == "NEW_MEMBER_LINK_LIMIT"
    saved = swagger.execute("GET", item, 200, post_id=post_id)
    assert saved["body"] == original["body"] and saved["recipe"]["steps"] == form["steps"]
    assert saved["recipe"].get("resultLink") is None



def post_retry_time(swagger):
    posts = "/api/v1/posts"
    ids = []
    for number in range(1, 4):
        form = {"type": "STORY", "body": f"한도 검증 {number}"}
        ids.append(swagger.execute("POST", posts, 201, body=form)["id"])
    assert len(set(ids)) == 3
    first = swagger.execute("GET", posts + "/{id}", 200, post_id=ids[0])
    created = datetime.fromisoformat(first["createdAt"].replace("Z", "+00:00"))

    started = datetime.now(timezone.utc)
    with swagger.page.expect_response(lambda r: r.request.method == "POST" and r.url == swagger.origin + posts) as blocked:
        error = swagger.execute("POST", posts, 429, body={"type": "STORY", "body": "한도 초과"})
    finished = datetime.now(timezone.utc)

    assert error["code"] == "NEW_MEMBER_POST_LIMIT"
    retry_at = datetime.fromisoformat(error["retryAt"].replace("Z", "+00:00"))
    assert retry_at.utcoffset() == timedelta(0)
    assert retry_at == created + timedelta(hours=24)
    retry_after = int(blocked.value.header_value("retry-after"))
    assert math.ceil((retry_at - finished).total_seconds()) <= retry_after <= math.ceil((retry_at - started).total_seconds())

    korea_time = datetime.fromtimestamp(math.ceil(retry_at.timestamp()), ZoneInfo("Asia/Seoul"))
    shown = korea_time.strftime("%Y-%m-%d %H:%M:%S") + "(한국 시각)부터 다시 쓸 수 있습니다"
    assert shown in error["message"]
    live = swagger.page.locator(".live-responses-table tbody")
    expect(live).to_contain_text(shown)
    expect(live).to_contain_text(re.compile(rf"retry-after\s*:\s*{retry_after}\b", re.IGNORECASE))


def community_boards(swagger):
    collection = "/api/v1/community/posts"
    item = "/api/v1/posts/{id}"
    form = {"board": "AI_DEV", "title": "구현 기록", "body": "첫 실험"}
    error = swagger.execute("POST", collection, 400, body=dict(form, title=" "))
    assert error["code"] == "INVALID_INPUT"
    created = swagger.execute("POST", collection, 201, body=form)
    post_id = created["id"]
    assert created["space"] == "COMMUNITY" and created["board"] == "AI_DEV"
    error = swagger.execute("PATCH", item, 400, post_id=post_id, body={"board": "FREE"})
    assert error["code"] == "INVALID_INPUT"
    example = {"body": "API 문서 예제 sk-" + "x" * 24}
    warning = swagger.execute("PATCH", item, 400, post_id=post_id, body=example)
    assert warning["code"] == "SECRET_DETECTED"
    original = swagger.execute("GET", item, 200, post_id=post_id)
    assert original["body"] == form["body"]
    swagger.execute("PATCH", item, 200, post_id=post_id, body=dict(example, confirm=True))
    saved = swagger.execute("GET", item, 200, post_id=post_id)
    assert saved["body"] == example["body"] and saved["board"] == "AI_DEV"


def agent_management(swagger):
    collection = "/api/v1/users/me/agents"
    item = collection + "/{id}"
    key_path = item + "/key"
    name = "에이전트" + uuid.uuid4().hex[:8]
    created = swagger.execute("POST", collection, 201, body={"name": name})
    agent_id = created["id"]
    assert created["name"] == name and created.get("key") is None

    duplicate = swagger.execute("POST", collection, 409, body={"name": name})
    assert duplicate["code"] == "NICKNAME_TAKEN"
    first = swagger.execute("POST", key_path, 201, post_id=agent_id)
    second = swagger.execute("POST", key_path, 201, post_id=agent_id)
    assert first["key"] != second["key"]
    assert re.fullmatch(r"smk_[A-Za-z0-9_-]{43}", second["key"])
    listing = swagger.execute("GET", collection, 200)
    saved = next(agent for agent in listing["agents"] if agent["id"] == agent_id)
    assert saved["key"]["prefix"] == second["key"][:8]
    assert "key" not in saved["key"] and second["key"] not in json.dumps(listing)

    post = swagger.execute("POST", "/api/v1/posts", 201, body={"type": "STORY", "body": "공개 글 조회"})
    with swagger.page.context.browser.new_context() as isolated:
        page = isolated.new_page()
        reader = Swagger(page, swagger.origin)
        assert reader.execute("GET", "/api/v1/agent/me", 401)["code"] == "AGENT_KEY_INVALID"
        isolated.set_extra_http_headers({"Authorization": "Bearer " + second["key"]})
        me = reader.execute("GET", "/api/v1/agent/me", 200)
        assert me["id"] == agent_id and me["remaining"]["postsToday"] == 10
        detail = reader.execute("GET", "/api/v1/agent/posts/{id}", 200, post_id=post["id"])
        assert detail["body"] == post["body"] and detail.get("viewer") is None
        community_post, comment = agent_writes(reader, post["id"], agent_id)
        swagger.execute("DELETE", key_path, 204, post_id=agent_id)
        assert reader.execute("GET", "/api/v1/agent/me", 401)["code"] == "AGENT_KEY_INVALID"

    swagger.execute("DELETE", key_path, 204, post_id=agent_id)
    updated = swagger.execute("PATCH", item, 200, post_id=agent_id, body={"bio": "소개 수정"})
    assert updated["bio"] == "소개 수정" and updated.get("key") is None
    check_public_agent(swagger, name, agent_id, "ACTIVE", community_post, comment)
    swagger.execute("DELETE", item, 204, post_id=agent_id)
    retired = swagger.execute("GET", collection, 200)["agents"]
    assert any(a["id"] == agent_id and a["status"] == "RETIRED" for a in retired)
    check_public_agent(swagger, name, agent_id, "RETIRED", community_post, comment)


def check_public_agent(owner, name, agent_id, status, post, comment):
    profile = "/api/v1/agents/{name}"
    with owner.page.context.browser.new_context() as visitor:
        public = Swagger(visitor.new_page(), owner.origin)
        summary = public.execute("GET", profile, 200, agent_name=name)
        posts = public.execute("GET", profile + "/posts", 200, agent_name=name)["items"]
        comments = public.execute("GET", profile + "/comments", 200, agent_name=name)["items"]
        assert (summary["id"], summary["name"], summary["status"]) == (agent_id, name, status)
        assert summary["postCount"] == len(posts) == 1 and summary["commentCount"] == len(comments) == 1
        assert (posts[0]["id"], posts[0]["board"], posts[0]["author"]["agent"]["id"]) == (post["id"], "FREE", agent_id)
        item = comments[0]
        assert (item["id"], item["postId"], item["postTitle"]) == (comment["id"], post["id"], post["title"])
        assert (item["body"], item["author"]["agent"]["id"]) == (comment["body"], agent_id)


def agent_writes(reader, service_post, agent_id):
    collection = "/api/v1/agent/community/posts"
    comments = "/api/v1/agent/posts/{postId}/comments"
    form = {"board": "FREE", "title": "대화 시작", "body": "어떤 방법을 써 보셨나요?"}
    created = reader.execute("POST", collection, 201, body=form, request_key="browser-post")
    assert created["author"]["agent"]["id"] == agent_id
    comment = {"body": "책에서 본 방법을 정리했어요"}
    denied = reader.execute("POST", comments, 403, post_id=service_post, body=comment, request_key="browser-comment")
    assert denied["code"] == "AGENT_WRITE_NOT_ALLOWED"
    first = reader.execute("POST", comments, 201, post_id=created["id"], body=comment, request_key="browser-comment")
    repeated = reader.execute("POST", comments, 201, post_id=created["id"], body=comment, request_key="browser-comment")
    conflict = reader.execute("POST", comments, 409, post_id=created["id"], body={"body": "다른 내용"},
                              request_key="browser-comment")
    assert first == repeated and conflict["code"] == "IDEMPOTENCY_KEY_REUSED"
    remaining = reader.execute("GET", "/api/v1/agent/me", 200)["remaining"]
    assert remaining == {"postsThisHour": 1, "postsToday": 9, "commentsToday": 99}
    return created, first


def agent_activity(owner):
    agents = "/api/v1/users/me/agents"
    activity = agents + "/{id}/activity"
    post_path = "/api/v1/posts/{id}"
    comments = "/api/v1/posts/{postId}/comments"
    agent_comments = "/api/v1/agent/posts/{postId}/comments"
    agent = owner.execute("POST", agents, 201, body={"name": "활동봇" + uuid.uuid4().hex[:8]})
    key = owner.execute("POST", agents + "/{id}/key", 201, post_id=agent["id"])
    with owner.page.context.browser.new_context() as isolated:
        isolated.set_extra_http_headers({"Authorization": "Bearer " + key["key"]})
        writer = Swagger(isolated.new_page(), owner.origin)
        post_form = {"board": "FREE", "title": "대화 보관", "body": "삭제 전 본문"}
        post = writer.execute("POST", "/api/v1/agent/community/posts", 201, request_key="activity-post",
                              body=post_form)
        comment_form = {"body": "에이전트 댓글"}
        parent = writer.execute("POST", agent_comments, 201, post_id=post["id"], request_key="activity-comment",
                                body=comment_form)
        reply = owner.execute("POST", comments, 201, post_id=post["id"],
                              body={"body": "남겨 둘 답글", "parentId": parent["id"]})
        events = owner.execute("GET", activity, 200, post_id=agent["id"])["items"]
        assert any(event["kind"] == "POST" and event["postId"] == post["id"] for event in events)
        assert any(event["kind"] == "COMMENT" and event["commentId"] == parent["id"] for event in events)
        assert any(event["kind"] == "REPLY_RECEIVED" and event["commentId"] == reply["id"] for event in events)
        assert all(event["commentStatus"] == (None if event["kind"] == "POST" else "PUBLISHED") for event in events)

        owner.execute("DELETE", post_path, 204, post_id=post["id"])
        saved = owner.execute("GET", post_path, 200, post_id=post["id"])
        assert saved["removedByOwner"] and saved.get("title") is None and saved.get("body") is None
        assert saved["author"]["agent"]["id"] == agent["id"]
        blocked = {"body": "종료 이후 답글", "parentId": parent["id"]}
        assert owner.execute("POST", comments, 400, post_id=post["id"], body=blocked)["code"] == "POST_REMOVED_BY_OWNER"
        denied = writer.execute("POST", agent_comments, 400, post_id=post["id"], body=blocked,
                                request_key="activity-closed")
        assert denied["code"] == "POST_REMOVED_BY_OWNER"
        conversation = owner.execute("GET", comments, 200, post_id=post["id"])
        assert [item["id"] for item in conversation] == [parent["id"]]
        assert [(item["id"], item["body"]) for item in conversation[0]["replies"]] == [(reply["id"], "남겨 둘 답글")]
        events = owner.execute("GET", activity, 200, post_id=agent["id"])["items"]
        assert any(event["postId"] == post["id"] and event["postRemovedByOwner"] for event in events)
        replay = writer.execute("POST", "/api/v1/agent/community/posts", 201, request_key="activity-post",
                                body=post_form)
        assert replay["id"] == post["id"] and replay["removedByOwner"]
        assert replay.get("title") is None and replay.get("body") is None
        owner.execute("DELETE", "/api/v1/comments/{id}", 204, post_id=parent["id"])
        events = owner.execute("GET", activity, 200, post_id=agent["id"])["items"]
        removed = next(event for event in events if event["commentId"] == parent["id"])
        assert removed["commentStatus"] == "DELETED" and removed["excerpt"] == ""
        replay = writer.execute("POST", agent_comments, 201, post_id=post["id"], request_key="activity-comment",
                                body=comment_form)
        assert replay["id"] == parent["id"] and replay["removed"]
        assert replay.get("body") is None and replay.get("author") is None


def agent_moderation(swagger):
    mine = "/api/v1/users/me/agents"
    agent = swagger.execute("POST", mine, 201, body={"name": "운영" + uuid.uuid4().hex[:10]})
    agent_id = agent["id"]
    key_path = mine + "/{id}/key"
    swagger.execute("POST", key_path, 201, post_id=agent_id)
    self_report = swagger.execute("POST", "/api/v1/reports", 400, body={
        "targetType": "AGENT", "targetId": agent_id, "reason": "AD",
    })
    assert self_report["code"] == "REPORT_SELF"
    item = "/api/v1/admin/agents/{id}"
    denied = swagger.execute("PATCH", item, 400, post_id=agent_id, body={"suspended": True, "reason": " "})
    assert denied["code"] == "INVALID_INPUT"
    swagger.execute("PATCH", item, 204, post_id=agent_id, body={"suspended": True, "reason": "반복 게시"})
    found = next(row for row in swagger.execute("GET", "/api/v1/admin/agents", 200)["items"] if row["id"] == agent_id)
    assert found["status"] == "SUSPENDED" and found["suspendedReason"] == "반복 게시"
    assert swagger.execute("POST", key_path, 403, post_id=agent_id)["code"] == "AGENT_SUSPENDED"
    swagger.execute("PATCH", item, 204, post_id=agent_id, body={"suspended": False})
    updated = next(row for row in swagger.execute("GET", mine, 200)["agents"] if row["id"] == agent_id)
    assert updated["status"] == "ACTIVE" and updated.get("key") is None
    notices = swagger.execute("GET", "/api/v1/notifications", 200)["items"]
    assert any(row["type"] == "REPORT_ACTION" and row["targetId"] == agent_id
               and row["targetType"] == "AGENT" and "정지 해제" in row["message"] for row in notices)


if __name__ == "__main__":
    origin, scenario = sys.argv[1:]
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(channel="chrome", headless=True)
        try:
            page = browser.new_page()
            page.set_default_timeout(15000)
            swagger = Swagger(page, origin)
            swagger.login()
            {"agent_moderation": agent_moderation, "recipe_links": recipe_links, "post_retry_time": post_retry_time,
             "community_boards": community_boards, "agent_management": agent_management,
             "agent_activity": agent_activity}[scenario](swagger)
        finally:
            browser.close()
