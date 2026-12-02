#!/usr/bin/env bash
# 받은 jar로 이미지를 만들고 운영 묶음을 교체한다. 실패하면 이전 묶음과 이미지로 되돌린다
set -euo pipefail
cd "$(dirname "$0")"
sha=${1:?}
root=${SEOMEOKI_ROOT:?}
set -a
. "$root/.env"
set +a

# $1 묶음 폴더의 compose 파일로 실행한다
stack() { local dir=$1; shift; docker compose --progress quiet --env-file "$root/.env" -f "$dir/compose.yaml" "$@"; }
healthy() {
  for _ in $(seq 90); do
    curl -fs -o /dev/null --max-time 3 http://127.0.0.1:18110/api/v1/posts && return 0
    sleep 2
  done
  return 1
}
# 게이트웨이 설정은 실행 중인 묶음이 지워져도 남도록 루트에 두고, 파일 마운트가 새 파일을 읽도록 다시 만든다
switch() {
  local dir=$1
  install -m 644 "$dir/nginx.conf" "$root/nginx.conf" &&
    API_IMAGE=seomeoki-api:$(basename "$dir") stack "$dir" up -d --remove-orphans &&
    API_IMAGE=seomeoki-api:$(basename "$dir") stack "$dir" up -d --no-deps --force-recreate web &&
    healthy
}

here=$(pwd)
previous=$(cat "$root/api-sha" 2>/dev/null || true)
docker build -q -t "seomeoki-api:$sha" . >/dev/null

cat > "$root/s3.json" <<JSON
{"identities": [
  {"name": "app", "credentials": [{"accessKey": "$STORAGE_ACCESS_KEY", "secretKey": "$STORAGE_SECRET_KEY"}],
   "actions": ["Admin", "Read", "List", "Tagging", "Write"]},
  {"name": "anonymous", "actions": ["Read:seomeoki"]}
]}
JSON
mkdir -p "$root/web"

if ! switch "$here"; then
  echo "새 API 교체나 응답 확인에 실패했습니다" >&2
  API_IMAGE=seomeoki-api:$sha stack "$here" logs --tail 80 api >&2 || true
  prev_dir=$root/api/releases/$previous
  if [[ -n $previous && -d $prev_dir ]] && switch "$prev_dir"; then
    echo "이전 묶음으로 되돌림 $previous" >&2
  elif [[ -n $previous ]]; then
    echo "이전 묶음 복구에도 실패했습니다" >&2
  fi
  exit 1
fi

# 버킷이 없으면 만든다
API_IMAGE=seomeoki-api:$sha
export API_IMAGE
stack "$here" exec -T s3 sh -c 'echo "s3.bucket.list" | weed shell' 2>/dev/null | grep -qw seomeoki ||
  stack "$here" exec -T s3 sh -c 'echo "s3.bucket.create -name seomeoki" | weed shell' >/dev/null 2>&1

install -m 755 receive.sh "$root/receive.sh"
echo "$sha" > "$root/api-sha"
docker image ls seomeoki-api --format '{{.Repository}}:{{.Tag}}' |
  grep -vxF -e "seomeoki-api:$sha" -e "seomeoki-api:${previous:-none}" | xargs -r docker rmi >/dev/null || true
