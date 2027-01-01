#!/bin/sh
# DB를 압축 덤프하고 14일 지난 덤프를 지운다. 사용법: sh deploy/backup.sh [저장 폴더]
set -eu
cd "$(dirname "$0")/.."
: "${COMPOSE_FILE:=compose.prod.yaml}" "${COMPOSE_ENV_FILES:=prod.env}"
export COMPOSE_FILE COMPOSE_ENV_FILES

dir=${1:-backups}
umask 077
mkdir -p "$dir"
file="$dir/kraft-$(date +%Y%m%d-%H%M%S).sql"
trap 'rm -f "$file"' EXIT

# 파이프로 바로 압축하면 덤프 실패가 가려지므로 파일에 먼저 쓴다.
docker compose exec -T db sh -c \
  'MYSQL_PWD="$MARIADB_PASSWORD" exec mariadb-dump --single-transaction --default-character-set=utf8mb4 -u "$MARIADB_USER" "$MARIADB_DATABASE"' \
  > "$file"
gzip -c "$file" > "$file.gz"

find "$dir" -name 'kraft-*.sql.gz' -mtime +14 -delete
echo "$file.gz"
