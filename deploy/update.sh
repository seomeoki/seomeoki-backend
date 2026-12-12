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
bucket_ready() {
  API_IMAGE=seomeoki-api:$sha stack "$here" exec -T s3 sh -c 'echo "s3.bucket.list" | weed shell' 2>/dev/null | grep -qw seomeoki
}
ensure_bucket() {
  bucket_ready || {
    API_IMAGE=seomeoki-api:$sha stack "$here" exec -T s3 sh -c 'echo "s3.bucket.create -name seomeoki" | weed shell' >/dev/null &&
      bucket_ready
  }
}

here=$(pwd)
previous=$(cat "$root/api-sha" 2>/dev/null || true)
if [[ $sha != "$previous" ]] || ! docker image inspect "seomeoki-api:$sha" >/dev/null 2>&1; then
  docker build -q -t "seomeoki-api:$sha" . >/dev/null
fi

# 배포가 바뀌어도 같은 모델 키를 복호화한다
if [[ -z ${AGENT_ENCRYPTION_KEY:-} ]]; then
  if [[ ! -e "$root/agent-encryption.key" ]]; then
    (umask 077 && openssl rand -base64 32 > "$root/agent-encryption.key.next")
    mv "$root/agent-encryption.key.next" "$root/agent-encryption.key"
  fi
  AGENT_ENCRYPTION_KEY=$(cat "$root/agent-encryption.key")
  [[ -n $AGENT_ENCRYPTION_KEY ]]
  export AGENT_ENCRYPTION_KEY
fi

(umask 077 && touch "$root/s3.json")
chmod 600 "$root/s3.json"
cat > "$root/s3.json" <<JSON
{"identities": [
  {"name": "app", "credentials": [{"accessKey": "$STORAGE_ACCESS_KEY", "secretKey": "$STORAGE_SECRET_KEY"}],
   "actions": ["Read:seomeoki", "Write:seomeoki", "List:seomeoki"]},
  {"name": "anonymous", "actions": ["Read:seomeoki"]}
]}
JSON
mkdir -p "$root/web"
install -m 755 receive.sh "$root/receive.sh.next"
printf '%s\n' "$sha" > "$root/api-sha.next"
trap 'rm -f "$root/receive.sh.next" "$root/api-sha.next"' EXIT

if ! { switch "$here" && ensure_bucket && mv -f "$root/receive.sh.next" "$root/receive.sh" && mv -f "$root/api-sha.next" "$root/api-sha"; }; then
  echo "새 API 또는 이미지 저장소를 확인하지 못했습니다" >&2
  prev_dir=$root/api/releases/$previous
  if [[ -n $previous && -d $prev_dir ]] && switch "$prev_dir"; then
    install -m 755 "$prev_dir/receive.sh" "$root/receive.sh"
    echo "이전 묶음으로 되돌림 $previous" >&2
  elif [[ -n $previous ]]; then
    echo "이전 묶음 복구에도 실패했습니다" >&2
  fi
  exit 1
fi

# 매일 새벽 백업한다. 결과는 시스템 로그에 남는다
install -m 755 backup.sh "$root/backup.sh"
job="17 4 * * * SEOMEOKI_ROOT=$root bash $root/backup.sh 2>&1 | logger -t seomeoki-backup"
{ crontab -l 2>/dev/null | grep -v seomeoki-backup || true; echo "$job"; } | crontab -

docker image ls seomeoki-api --format '{{.Repository}}:{{.Tag}}' |
  grep -vxF -e "seomeoki-api:$sha" -e "seomeoki-api:${previous:-none}" | xargs -r docker rmi >/dev/null || true
