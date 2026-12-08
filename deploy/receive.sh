#!/usr/bin/env bash
# 배포 키의 강제 명령. 사용법 receive.sh api 또는 web
# 커밋 SHA는 SSH 명령으로, 배포 묶음은 표준 입력의 tar.gz로 받는다
set -euo pipefail

update_link() {
  ln -sfn "$1" "$2.new"
  mv -Tf "$2.new" "$2"
}

# 실행 중 이 파일이 바뀌어도 영향이 없도록 함수로 감싼다
main() (
  local kind=${1:-} sha=${SSH_ORIGINAL_COMMAND:-}
  [[ $kind == api || $kind == web ]] || { echo "api 또는 web만 배포할 수 있습니다" >&2; exit 2; }
  [[ $sha =~ ^[0-9a-f]{40}$ ]] || { echo "배포할 커밋 SHA가 필요합니다" >&2; exit 2; }
  local root
  root=$(cd "$(dirname "$0")" && pwd)
  exec 9>"$root/.deploy.lock"
  flock -w 900 9

  local releases=$root/$kind/releases dir=$root/$kind/releases/$sha staging
  mkdir -p "$releases"
  staging=$(mktemp -d "$releases/.incoming.XXXXXXXX")
  trap 'rm -rf -- "$staging"' EXIT
  tar -xz -C "$staging" --no-same-owner
  if [[ $kind == web ]]; then
    test -s "$staging/index.html"
    chmod 755 "$staging"
  else
    local file
    for file in app.jar compose.yaml Dockerfile nginx.conf update.sh receive.sh backup.sh; do
      test -s "$staging/$file"
    done
  fi
  if [[ ! -d $dir ]]; then
    mv -T "$staging" "$dir"
  else
    local exclude=()
    if [[ $kind == api ]]; then
      # 같은 소스를 다시 빌드한 jar는 최초에 보관한 파일을 사용한다
      exclude=(--exclude=app.jar)
    fi
    if ! diff -qr "${exclude[@]}" "$dir" "$staging" >/dev/null; then
      echo "같은 커밋의 기존 배포 파일과 내용이 다릅니다" >&2
      exit 1
    fi
  fi

  if [[ $kind == api ]]; then
    SEOMEOKI_ROOT=$root bash "$dir/update.sh" "$sha"
  else
    local previous
    previous=$(readlink "$root/web/current" || true)
    if [[ -n $previous && $previous != "releases/$sha" ]]; then
      update_link "$previous" "$root/web/pending-previous"
    fi
    update_link "releases/$sha" "$root/web/current"
    local homepage="$dir/index.html"
    if [[ -f "$dir/home.html" ]]; then homepage="$dir/home.html"; fi
    if ! curl -fsS --max-time 5 http://127.0.0.1:18110/ | cmp -s - "$homepage"; then
      if [[ -n $previous ]]; then
        update_link "$previous" "$root/web/current"
      else
        rm -f "$root/web/current"
      fi
      rm -f "$root/web/pending-previous"
      echo "새 프론트 화면을 확인하지 못해 배포를 취소했습니다" >&2
      exit 1
    fi
    if [[ -n $previous && $previous != "releases/$sha" ]]; then
      local i target
      for i in 4 3 2; do
        if target=$(readlink "$root/web/previous.$((i - 1))"); then
          update_link "$target" "$root/web/previous.$i"
        fi
      done
      update_link "$previous" "$root/web/previous.1"
    fi
    rm -f "$root/web/pending-previous"
  fi

  # 최근 5개 묶음만 남긴다
  touch "$dir"
  local expired
  while IFS= read -r expired; do
    if [[ $kind == web ]]; then
      local link
      for link in "$root/web/current" "$root/web"/previous.[1-4]; do
        if [[ $link -ef $expired ]]; then
          continue 2
        fi
      done
    fi
    if [[ ${expired##*/} =~ ^[0-9a-f]{40}$ && $expired != "$dir" ]]; then
      rm -rf -- "$expired"
    fi
  done < <(ls -1dt "$releases"/* | tail -n +6)
  echo "배포 완료 $kind $sha"
)
main "$@"
