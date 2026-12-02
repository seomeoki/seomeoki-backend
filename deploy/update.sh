#!/usr/bin/env bash
# 받은 jar로 이미지를 만들고 운영 묶음을 교체한다. 응답이 없으면 이전 이미지로 되돌린다
set -euo pipefail
cd "$(dirname "$0")"
sha=${1:?}
root=${SEOMEOKI_ROOT:?}
set -a
. "$root/.env"
set +a

stack() { docker compose --progress quiet --env-file "$root/.env" -f compose.yaml "$@"; }
healthy() {
  for _ in $(seq 90); do
    curl -fs -o /dev/null --max-time 3 http://127.0.0.1:18110/api/v1/posts && return 0
    sleep 2
  done
  return 1
}

image=seomeoki-api:$sha
export API_IMAGE=$image
previous=$(cat "$root/api-image" 2>/dev/null || true)
docker build -q -t "$image" . >/dev/null

# 저장소 계정 설정과 게이트웨이 설정은 실행 중인 묶음이 지워져도 남도록 루트에 둔다
cat > "$root/s3.json" <<JSON
{"identities": [
  {"name": "app", "credentials": [{"accessKey": "$STORAGE_ACCESS_KEY", "secretKey": "$STORAGE_SECRET_KEY"}],
   "actions": ["Admin", "Read", "List", "Tagging", "Write"]},
  {"name": "anonymous", "actions": ["Read:seomeoki"]}
]}
JSON
install -m 644 nginx.conf "$root/nginx.conf"
install -m 755 receive.sh "$root/receive.sh"
mkdir -p "$root/web"

stack up -d --remove-orphans
# 파일 마운트는 처음 파일을 붙잡으므로 새 설정을 읽도록 다시 만든다
stack up -d --no-deps --force-recreate web

if ! healthy; then
  echo "새 API가 응답하지 않습니다" >&2
  stack logs --tail 80 api >&2 || true
  if [[ -n $previous ]]; then
    API_IMAGE=$previous stack up -d
    healthy && echo "이전 이미지로 되돌림 $previous" >&2
  fi
  exit 1
fi

# 버킷이 없으면 만든다
stack exec -T s3 sh -c 'echo "s3.bucket.list" | weed shell' 2>/dev/null | grep -qw seomeoki ||
  stack exec -T s3 sh -c 'echo "s3.bucket.create -name seomeoki" | weed shell' >/dev/null 2>&1

echo "$image" > "$root/api-image"
docker image ls seomeoki-api --format '{{.Repository}}:{{.Tag}}' |
  grep -vxF -e "$image" -e "${previous:-none}" | xargs -r docker rmi >/dev/null || true
