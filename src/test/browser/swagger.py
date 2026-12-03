import json
import sys
import uuid

from playwright.sync_api import expect, sync_playwright


class Swagger:
    def __init__(self, page, origin):
        self.page = page
        self.origin = origin
        self.docs = origin + "/swagger-ui/index.html"

    def execute(self, method, path, expected_status, *, body=None, post_id=None):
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
            operation.locator('[data-param-name="id"] input').fill(str(post_id))
            url = url.replace("{id}", str(post_id))
        if body is not None:
            operation.locator(".opblock-section-request-body textarea").fill(json.dumps(body, ensure_ascii=False))
        with self.page.expect_response(lambda r: r.url == url and r.request.method == method) as received:
            operation.get_by_role("button", name="Execute", exact=True).click()
        response = received.value
        payload = response.json()
        assert response.status == expected_status, (method, path, response.status, payload)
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
            "nickname": "검증" + uuid.uuid4().hex[:10], "topicIds": [], "toolIds": [], "agreed": True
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


if __name__ == "__main__":
    origin, scenario = sys.argv[1:]
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(channel="chrome", headless=True)
        try:
            page = browser.new_page()
            page.set_default_timeout(15000)
            swagger = Swagger(page, origin)
            swagger.login()
            {"recipe_links": recipe_links}[scenario](swagger)
        finally:
            browser.close()
