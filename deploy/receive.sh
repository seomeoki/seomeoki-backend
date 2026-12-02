#!/usr/bin/env bash
# 배포 키의 강제 명령. 사용법 receive.sh api 또는 web
# 커밋 SHA는 SSH 명령으로, 배포 묶음은 표준 입력의 tar.gz로 받는다
set -euo pipefail

# 실행 중 이 파일이 바뀌어도 영향이 없도록 함수로 감싼다
main() {
  local kind=${1:-} sha=${SSH_ORIGINAL_COMMAND:-}
  [[ $kind == api || $kind == web ]] || { echo "api 또는 web만 배포할 수 있습니다" >&2; exit 2; }
  [[ $sha =~ ^[0-9a-f]{40}$ ]] || { echo "배포할 커밋 SHA가 필요합니다" >&2; exit 2; }
  local root
  root=$(cd "$(dirname "$0")" && pwd)
  exec 9>"$root/.deploy.lock"
  flock -w 900 9

  local dir=$root/$kind/releases/$sha
  rm -rf "$dir"
  mkdir -p "$dir"
  tar -xz -C "$dir" --no-same-owner

  if [[ $kind == api ]]; then
    SEOMEOKI_ROOT=$root bash "$dir/update.sh" "$sha"
  else
    test -f "$dir/index.html"
    ln -sfn "releases/$sha" "$root/web/current.new"
    mv -Tf "$root/web/current.new" "$root/web/current"
    curl -fsS -o /dev/null --max-time 5 http://127.0.0.1:18110/
  fi

  # 최근 5개 묶음만 남긴다
  ls -1dt "$root/$kind/releases"/* | tail -n +6 | xargs -r rm -rf
  echo "배포 완료 $kind $sha"
}
main "$@"
