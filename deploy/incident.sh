#!/usr/bin/env bash
# First steps after a break-in. Runs on the server, in /opt/townpet:
#   deploy/incident.sh snapshot    keeps logs and records as evidence; do this first
#   deploy/incident.sh lock        nobody can write or sign in any more; reading goes on
#   deploy/incident.sh unlock
#   deploy/incident.sh logout-all  ends the session of every member and operator
# docs/운영/침해사고-대응-절차.md says when to use which.
set -Eeuo pipefail

POSTGRES_CONTAINER="${POSTGRES_CONTAINER:-townpet-postgres}"
BACKEND_CONTAINER="${BACKEND_CONTAINER:-townpet-backend}"
MAINTENANCE_FILE="${MAINTENANCE_FILE:-/tmp/townpet-maintenance}"
BACKUP_DIR="${BACKUP_DIR:-/opt/backups}"

run_sql() {
  docker exec -i "$POSTGRES_CONTAINER" sh -c \
    'exec psql -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
}

snapshot() {
  umask 077
  # Backups are pruned by their name, townpet-20*, so this folder stays until someone removes it.
  local folder container
  folder="$BACKUP_DIR/incident-$(date -u +%Y%m%dT%H%M%SZ)"
  mkdir "$folder"
  docker ps --all --no-trunc > "$folder/containers.txt"
  for container in $(docker ps --all --format '{{.Names}}'); do
    docker logs --timestamps "$container" > "$folder/$container.log" 2>&1 || true
    # Named fields only: the whole description would include the secrets in the environment.
    docker inspect --format \
      '{{.Name}} image={{.Config.Image}} id={{.Image}} created={{.Created}} started={{.State.StartedAt}} status={{.State.Status}} restarts={{.RestartCount}}' \
      "$container" >> "$folder/container-states.txt"
  done
  # The deploy account may not read these, and then journalctl prints nothing but still succeeds.
  journalctl --quiet --unit ssh --no-pager --lines 5000 > "$folder/server-logins.txt" 2>/dev/null || true
  run_sql > "$folder/sign-in-records.csv" <<'SQL'
COPY (SELECT * FROM identity_auth_audit ORDER BY created_at) TO STDOUT WITH (FORMAT csv, HEADER);
SQL
  run_sql > "$folder/operator-actions.csv" <<'SQL'
COPY (SELECT * FROM moderation_action ORDER BY created_at) TO STDOUT WITH (FORMAT csv, HEADER);
SQL
  run_sql > "$folder/operators.csv" <<'SQL'
COPY (SELECT member_id, email, role, enabled FROM identity_credential WHERE role <> 'MEMBER')
  TO STDOUT WITH (FORMAT csv, HEADER);
SQL
  echo "증거를 저장했습니다: $folder"
  du -sh "$folder" | cut -f1
  if [ ! -s "$folder/server-logins.txt" ]; then
    echo "서버 접속 기록(SSH)은 빠졌습니다. root로 접속해 아래를 실행하세요."
    echo "journalctl --unit ssh --no-pager --lines 5000 > $folder/server-logins.txt"
  fi
}

lock() {
  # A backup removes only an empty file when it ends, so the text keeps this lock in place.
  docker exec "$BACKEND_CONTAINER" sh -c 'echo incident > "$1"' sh "$MAINTENANCE_FILE"
  echo "쓰기와 로그인을 막았습니다. 배포하면 풀리니 배포한 뒤에는 다시 실행하세요."
}

unlock() {
  docker exec "$BACKEND_CONTAINER" rm -f "$MAINTENANCE_FILE"
  echo "쓰기와 로그인을 다시 열었습니다."
}

logout_all() {
  local answer
  read -r -p "운영자를 포함해 모든 회원이 로그아웃됩니다. 계속하려면 '모두 로그아웃'을 입력하세요: " answer
  [[ "$answer" == "모두 로그아웃" ]] || { echo "취소했습니다. 바뀐 것은 없습니다."; exit 1; }
  run_sql <<'SQL'
DELETE FROM spring_session WHERE principal_name IS NOT NULL;
SQL
  echo "모두 로그아웃시켰습니다."
}

case "${1:-}" in
  snapshot) snapshot ;;
  lock) lock ;;
  unlock) unlock ;;
  logout-all) logout_all ;;
  *) sed -n '2,7s/^# \{0,1\}//p' "$0"; exit 1 ;;
esac
