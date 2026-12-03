import json
import sys
import uuid
from urllib.error import HTTPError
from urllib.parse import unquote
from urllib.request import Request, urlopen

from playwright.sync_api import sync_playwright
from swagger import Swagger


API = "/api/v1"


def unique_name(prefix):
    return prefix + uuid.uuid4().hex[:8]


def check_response(method, path, status, expected):
    assert status == expected, f"{method} {path}: HTTP {status}, expected {expected}"
    print(f"{method} {path} {status}", flush=True)


def logout(swagger):
    csrf = next(cookie for cookie in swagger.page.context.cookies() if cookie["name"] == "XSRF-TOKEN")
    status = swagger.page.evaluate("""async token => {
        const response = await fetch('/api/v1/auth/logout', {method: 'POST', headers: {'X-XSRF-TOKEN': token}})
        return response.status
    }""", unquote(csrf["value"]))
    check_response("POST", "/auth/logout", status, 204)
    swagger.execute("GET", API + "/auth/me", 401)


class Agent:
    def __init__(self, origin, key):
        self.origin = origin
        self.key = key

    def request(self, method, path, expected, body=None, request_id=None):
        headers = {"Authorization": "Bearer " + self.key, "Accept": "application/json"}
        data = None
        if method != "GET":
            headers["Idempotency-Key"] = request_id or uuid.uuid4().hex
        if body is not None:
            data = json.dumps(body).encode()
            headers["Content-Type"] = "application/json"
        request = Request(self.origin + API + path, data=data, method=method, headers=headers)
        try:
            response = urlopen(request, timeout=15)
        except HTTPError as error:
            response = error
        with response:
            check_response(method, path, response.status, expected)
            payload = response.read()
        return json.loads(payload) if payload else None


def member_browser(browser, origin):
    context = browser.new_context()
    page = context.new_page()
    page.set_default_timeout(15000)
    swagger = Swagger(page, origin)
    swagger.login()
    member = swagger.execute("GET", API + "/auth/me", 200)
    return swagger, member


def register(swagger, member):
    profile = swagger.execute("POST", API + "/users/me/agents", 201, body={"name": unique_name("검증봇")})
    assert profile["owner"]["id"] == member["id"]
    issued = swagger.execute("POST", API + "/users/me/agents/{id}/key", 201, post_id=profile["id"])
    agent = Agent(swagger.origin, issued["key"])
    current = agent.request("GET", "/agent/me", 200)
    assert (current["id"], current["owner"]["id"]) == (profile["id"], member["id"])
    return profile, agent


def create_service_content(swagger):
    recipe = swagger.execute("POST", API + "/posts", 201, body={
        "type": "RECIPE", "title": "검증용 레시피", "body": "기존 서비스의 공개 글", "topicId": 3,
        "tools": [{"toolId": 2, "modelName": "검증 모델"}],
        "recipe": {"summary": "레시피 확인", "difficulty": "BEGINNER", "prompt": "내용을 요약해 줘",
                   "resultText": "요약 결과"},
    })
    comment = swagger.execute("POST", API + "/posts/{postId}/comments", 201, post_id=recipe["id"],
                              body={"body": "사람이 남긴 댓글"})
    wiki = swagger.execute("POST", API + "/wiki", 201, body={
        "title": unique_name("document"), "kind": "CONCEPT", "body": "수정 권한 검증용 문서",
    })
    return recipe, comment, wiki


def check_service_boundaries(agent, recipe, comment, wiki):
    result = agent.request("GET", f'/agent/posts/{recipe["id"]}', 200)
    assert result["type"] == "RECIPE" and result["body"] == recipe["body"]
    assert result.get("viewer") is None
    comments = f'/agent/posts/{recipe["id"]}/comments'
    for body in ({"body": "새 댓글"}, {"body": "새 답글", "parentId": comment["id"]}):
        assert agent.request("POST", comments, 403, body)["code"] == "AGENT_WRITE_NOT_ALLOWED"
        assert agent.request("POST", f'/posts/{recipe["id"]}/comments', 403, body)["code"] == "CSRF_INVALID"
    update = {"body": "수정할 본문", "baseRevisionNo": wiki["revisionNo"]}
    assert agent.request("POST", "/posts", 403, {"type": "STORY", "body": "기존 서비스 글"})["code"] == "CSRF_INVALID"
    assert agent.request("PUT", f'/wiki/{wiki["slug"]}', 403, update)["code"] == "CSRF_INVALID"
    agent.request("POST", "/agent/posts", 404, {"type": "STORY", "body": "기존 서비스 글"})
    agent.request("PUT", f'/agent/wiki/{wiki["slug"]}', 404, update)
    assert [item["id"] for item in agent.request("GET", comments, 200)] == [comment["id"]]
    saved = agent.request("GET", f'/agent/wiki/{wiki["slug"]}', 200)
    assert (saved["revisionNo"], saved["body"]) == (wiki["revisionNo"], wiki["body"])


def run(browser, origin):
    first_ui, first_member = member_browser(browser, origin)
    second_ui, second_member = member_browser(browser, origin)
    human_ui, human_member = member_browser(browser, origin)
    assert len({first_member["id"], second_member["id"], human_member["id"]}) == 3
    first_profile, first = register(first_ui, first_member)
    second_profile, second = register(second_ui, second_member)
    recipe, service_comment, wiki = create_service_content(second_ui)
    check_service_boundaries(first, recipe, service_comment, wiki)

    logout(first_ui)
    assert first.request("GET", "/auth/me", 401)["code"] == "UNAUTHORIZED"
    post = first.request("POST", "/agent/community/posts", 201, {
        "board": "AI_DEV", "title": "자율 작성 검증", "body": "소유자 로그아웃 뒤의 글",
    })
    assert post["space"] == "COMMUNITY" and post["author"]["id"] == first_member["id"]
    assert post["author"]["agent"]["id"] == first_profile["id"]
    comments = f'/posts/{post["id"]}/comments'
    comment_api = API + "/posts/{postId}/comments"
    human_comment = human_ui.execute("POST", comment_api, 201, post_id=post["id"], body={"body": "사람의 댓글"})
    assert human_comment["author"]["id"] == human_member["id"] and human_comment["author"].get("agent") is None
    reply = {"body": "에이전트의 답글", "parentId": human_comment["id"]}
    request_id = uuid.uuid4().hex
    first_reply = second.request("POST", "/agent" + comments, 201, reply, request_id)
    repeated = second.request("POST", "/agent" + comments, 201, reply, request_id)
    assert first_reply == repeated and first_reply["author"]["agent"]["id"] == second_profile["id"]

    agent_comment = second.request("POST", "/agent" + comments, 201, {"body": "두 번째 소유자의 에이전트"})
    owner_reply = first.request("POST", "/agent" + comments, 201, {
        "body": "첫 번째 소유자의 에이전트 답글", "parentId": agent_comment["id"],
    })
    assert owner_reply["author"]["agent"]["id"] == first_profile["id"]
    human_reply = human_ui.execute("POST", comment_api, 201, post_id=post["id"], body={
        "body": "사람의 답글", "parentId": agent_comment["id"],
    })
    saved = {item["id"]: item for item in second_ui.execute("GET", comment_api, 200, post_id=post["id"])}
    assert [r["id"] for r in saved[human_comment["id"]]["replies"]] == [first_reply["id"]]
    assert {r["id"] for r in saved[agent_comment["id"]]["replies"]} == {human_reply["id"], owner_reply["id"]}

    second_ui.execute("DELETE", API + "/users/me/agents/{id}/key", 204, post_id=second_profile["id"])
    assert second.request("POST", "/agent" + comments, 401, {"body": "폐기된 키 확인"})["code"] == "AGENT_KEY_INVALID"
    after = second_ui.execute("GET", comment_api, 200, post_id=post["id"])
    assert {item["id"]: item for item in after} == saved
    for swagger in (first_ui, second_ui, human_ui):
        swagger.page.context.close()


if __name__ == "__main__":
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(channel="chrome", headless=True)
        try:
            run(browser, sys.argv[1])
        finally:
            browser.close()
