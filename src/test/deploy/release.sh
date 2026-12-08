#!/usr/bin/env bash
set -euo pipefail

repo=$(cd "$(dirname "$0")/../../.." && pwd)
fixture=$(mktemp -d)
trap 'rm -rf "$fixture"' EXIT
export SEOMEOKI_ROOT=$fixture
export PATH="$fixture/bin:$PATH"
old=$(printf '%040d' 1)
new=$(printf '%040d' 2)
export TEST_NEW_SHA=$new
mkdir -p "$fixture/bin" "$fixture/bundle/assets"
cp "$repo/deploy/receive.sh" "$fixture/"
cat > "$fixture/bin/curl" <<'SH'
#!/usr/bin/env bash
set -eu
if [[ ${*: -1} == */api/v1/posts ]]; then
  [[ ${TEST_FAILURE:-} != api_health || $(cat "$SEOMEOKI_ROOT/running") != "$TEST_NEW_SHA" ]]
else
  [[ ${TEST_FAILURE:-} != web_health ]] || exit 1
  current="$SEOMEOKI_ROOT/web/current"
  if [[ -f "$current/home.html" && ${TEST_FAILURE:-} != wrong_page ]]; then
    cat "$current/home.html"
  else
    cat "$current/index.html"
  fi
fi
SH
cat > "$fixture/bin/docker" <<'SH'
#!/usr/bin/env bash
set -eu
case "$*" in
  *" up -d "*)
    sha=${API_IMAGE#*:}
    echo "$sha" > "$SEOMEOKI_ROOT/running"
    echo "${LOGIN_SUCCESS_URL:-}" > "$SEOMEOKI_ROOT/running-login-url"
    [[ ${TEST_FAILURE:-} != api_start || $sha != "$TEST_NEW_SHA" ]]
    ;;
  *s3.bucket.list*) [[ ${TEST_FAILURE:-} != bucket ]] && echo seomeoki ;;
  *s3.bucket.create*) [[ ${TEST_FAILURE:-} != bucket ]] ;;
esac
SH
printf '#!/bin/sh\nexit 0\n' > "$fixture/bin/sleep"
cat > "$fixture/bin/crontab" <<'SH'
#!/usr/bin/env bash
if [[ ${1:-} == -l ]]; then cat "$SEOMEOKI_ROOT/crontab" 2>/dev/null; else cat > "$SEOMEOKI_ROOT/crontab"; fi
SH
chmod +x "$fixture"/bin/*

web() {
  tar -cz -C "$fixture/bundle" . | SSH_ORIGINAL_COMMAND="$1" bash "$fixture/receive.sh" web
}
echo first > "$fixture/bundle/index.html"
echo first > "$fixture/bundle/assets/first.js"
web "$old"
web "$old"
echo changed > "$fixture/bundle/index.html"
if web "$old"; then exit 1; fi
test "$(cat "$fixture/web/current/index.html")" = first
echo second > "$fixture/bundle/index.html"
echo homepage > "$fixture/bundle/home.html"
mv "$fixture/bundle/assets/first.js" "$fixture/bundle/assets/second.js"
if TEST_FAILURE=web_health web "$new"; then exit 1; fi
test "$(readlink "$fixture/web/current")" = "releases/$old"
if TEST_FAILURE=wrong_page web "$new"; then exit 1; fi
test "$(readlink "$fixture/web/current")" = "releases/$old"
web "$new"
test "$(cat "$fixture/web/current/home.html")" = homepage
test "$(cat "$fixture/web/current/index.html")" = second
test "$(cat "$fixture/web/previous.1/assets/first.js")" = first
if printf 'invalid archive' | SSH_ORIGINAL_COMMAND="$new" bash "$fixture/receive.sh" web; then exit 1; fi
test "$(cat "$fixture/web/current/index.html")" = second

for sha in "$old" "$new"; do
  mkdir -p "$fixture/api/releases/$sha"
  cp "$repo"/deploy/{receive.sh,update.sh,compose.yaml,nginx.conf,backup.sh} "$fixture/api/releases/$sha/"
done
printf 'STORAGE_ACCESS_KEY=fixture\nSTORAGE_SECRET_KEY=fixture\n' > "$fixture/.env"
echo "$old" > "$fixture/api-sha"
for failure in api_start api_health bucket; do
  if TEST_FAILURE=$failure bash "$fixture/api/releases/$new/update.sh" "$new"; then exit 1; fi
  test "$(cat "$fixture/api-sha")" = "$old"
  test "$(cat "$fixture/running")" = "$old"
done
test ! -e "$fixture/crontab"
bash "$fixture/api/releases/$new/update.sh" "$new"
test "$(cat "$fixture/api-sha")" = "$new"

# 같은 커밋의 재빌드는 기존 운영 파일을 보존한다
third=$(printf '%040d' 3)
mkdir -p "$fixture/apibundle"
cp "$repo"/deploy/{receive.sh,update.sh,compose.yaml,nginx.conf,Dockerfile,backup.sh} "$fixture/apibundle/"
api() {
  tar -cz -C "$fixture/apibundle" . | SSH_ORIGINAL_COMMAND="$1" bash "$fixture/receive.sh" api
}
echo jar1 > "$fixture/apibundle/app.jar"
api "$third"
echo jar2 > "$fixture/apibundle/app.jar"
echo 'LOGIN_SUCCESS_URL=/updated' >> "$fixture/.env"
api "$third"
test "$(cat "$fixture/api/releases/$third/app.jar")" = jar1
test "$(cat "$fixture/running-login-url")" = /updated
echo changed >> "$fixture/apibundle/compose.yaml"
if api "$third"; then exit 1; fi
test "$(cat "$fixture/api/releases/$third/app.jar")" = jar1
cmp "$fixture/api/releases/$third/compose.yaml" "$repo/deploy/compose.yaml"
test "$(cat "$fixture/api-sha")" = "$third"

# 백업 예약은 배포를 반복해도 한 줄만 남는다
test -x "$fixture/backup.sh"
test "$(grep -c seomeoki-backup "$fixture/crontab")" = 1
