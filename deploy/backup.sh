#!/usr/bin/env bash
# DB와 이미지 저장소를 백업하고 30일이 지난 백업은 지운다
set -euo pipefail
dir=${SEOMEOKI_ROOT:?}/backups
umask 077
mkdir -p "$dir"
stamp=$(date +%Y%m%d-%H%M%S)

docker exec seomeoki-db-1 pg_dump -U seomeoki -d seomeoki -Fc > "$dir/db-$stamp.dump.part"
mv "$dir/db-$stamp.dump.part" "$dir/db-$stamp.dump"
# ponytail: 실행 중인 저장소 폴더를 그대로 묶는다. 업로드가 많아지면 weed shell 백업으로 바꾼다
docker run --rm -v seomeoki_s3data:/data:ro alpine tar -cz -C /data . > "$dir/s3-$stamp.tar.gz.part"
mv "$dir/s3-$stamp.tar.gz.part" "$dir/s3-$stamp.tar.gz"

# 새 백업이 끝난 뒤에만 지운다
find "$dir" -maxdepth 1 -type f -mtime +30 -delete
