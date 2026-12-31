#!/usr/bin/env bash
# Backs up the database and the photos, removes old backups and checks the free space.
# The crontab of the deploy user runs it every night at 04:30 in Korea, 03:30 in summer
# (the server uses Central European time):
# 30 20 * * * cd /opt/townpet && deploy/nightly-backup.sh >> /opt/backups/townpet-nightly.log 2>&1
set -Eeuo pipefail

COMPOSE_ENV_FILE="${COMPOSE_ENV_FILE:-/opt/townpet/secrets/portfolio.env}"
DEPLOY_LOCK_FILE="${DEPLOY_LOCK_FILE:-/tmp/portfolio-deploy.lock}"
LOCK_WAIT_SECONDS="${LOCK_WAIT_SECONDS:-3600}"
BACKUP_DIR="${BACKUP_DIR:-/opt/backups}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

[[ -f "$COMPOSE_ENV_FILE" ]] || { echo "env file is missing: $COMPOSE_ENV_FILE" >&2; exit 1; }

# The lock of deploy-netcup.sh: a deployment replaces the containers the backup reads.
exec 9>"$DEPLOY_LOCK_FILE"
flock -w "$LOCK_WAIT_SECONDS" 9 || { echo "a deployment held the lock for too long" >&2; exit 1; }

set -a
# The validated secret env file also names the alert addresses; values are never printed.
source "$COMPOSE_ENV_FILE"
set +a

failed=0
POSTGRES_CONTAINER=townpet-postgres \
MINIO_CONTAINER=townpet-minio \
BACKEND_CONTAINER=townpet-backend \
MINIO_ACCESS_KEY="$TOWNPET_MINIO_ACCESS_KEY" \
MINIO_SECRET_KEY="$TOWNPET_MINIO_SECRET_KEY" \
MINIO_BUCKET="$TOWNPET_MINIO_BUCKET" \
MINIO_PRESIGN_EXPIRY_SECONDS="$TOWNPET_MINIO_PRESIGN_EXPIRY_SECONDS" \
BACKUP_DIR="$BACKUP_DIR" \
  "$SCRIPT_DIR/backup-portfolio.sh" || failed=1

# Old backups go only after a new one exists.
if [[ "$failed" -eq 0 ]]; then
  BACKUP_DIR="$BACKUP_DIR" "$SCRIPT_DIR/prune-portfolio-backups.sh" || failed=1
fi
STORAGE_PATH="$BACKUP_DIR" "$SCRIPT_DIR/workload-budget-check.sh" || failed=1
exit "$failed"
