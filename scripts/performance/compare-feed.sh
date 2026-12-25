#!/usr/bin/env bash
# Compares the feed endpoints of two builds under the same load, on the same database server.
# Usage: compare-feed.sh <before.jar> <after.jar> <output directory>
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
BEFORE_JAR="$1"
AFTER_JAR="$2"
OUT_DIR="$3"
DB=townpet-feed-compare
DB_PORT=54341
K6_IMAGE="${TOWNPET_K6_IMAGE:-grafana/k6:0.52.0}"
DURATION="${DURATION:-15s}"
VUS_LIST="${VUS_LIST:-1 16}"
JAVA_OPTIONS="-Xmx768m -XX:ActiveProcessorCount=4"
PIDS=()

cleanup() {
  for pid in "${PIDS[@]:-}"; do [[ -n "$pid" ]] && kill "$pid" 2>/dev/null || true; done
  docker rm -f "$DB" >/dev/null 2>&1 || true
}
trap cleanup EXIT
mkdir -p "$OUT_DIR"

docker run -d --name "$DB" --cpus 4 --memory 2g --shm-size 256m \
  -e POSTGRES_USER=townpet_perf -e POSTGRES_PASSWORD=townpet_perf_local -e POSTGRES_DB=postgres \
  -p "127.0.0.1:$DB_PORT:5432" postgis/postgis:18-3.6 >/dev/null
sql() { docker exec -i "$DB" psql -q -v ON_ERROR_STOP=1 -U townpet_perf -h 127.0.0.1 "$@"; }
for _ in $(seq 1 60); do sql -d postgres -c 'SELECT 1' >/dev/null 2>&1 && break; sleep 1; done

start() { # name jar port
  sql -d postgres -c "CREATE DATABASE perf_$1"
  sql -d "perf_$1" -c 'CREATE EXTENSION IF NOT EXISTS postgis; CREATE EXTENSION IF NOT EXISTS citext;'
  # shellcheck disable=SC2086
  SPRING_PROFILES_ACTIVE=perf TOWNPET_PERF_PORT="$3" \
    TOWNPET_PERF_DB_URL="jdbc:postgresql://127.0.0.1:$DB_PORT/perf_$1" \
    java $JAVA_OPTIONS -jar "$2" >"$OUT_DIR/$1.log" 2>&1 &
  PIDS+=("$!")
  for _ in $(seq 1 90); do
    curl -fsS "http://127.0.0.1:$3/actuator/health/readiness" >/dev/null 2>&1 && break
    sleep 1
  done
  sql -d "perf_$1" -v scale=100000 <"$ROOT_DIR/scripts/performance/seed.sql" >/dev/null
  sql -d "perf_$1" <"$ROOT_DIR/scripts/performance/seed-likes.sql" >/dev/null
}
start before "$BEFORE_JAR" 8091
start after "$AFTER_JAR" 8092

load() { # version vus duration path result
  local port=8091
  [[ "$1" == after ]] && port=8092
  docker run --rm --add-host=host.docker.internal:host-gateway --user "$(id -u):$(id -g)" \
    -v "$ROOT_DIR/loadtest:/scripts:ro" -v "$OUT_DIR:/results" \
    -e BASE_URL="http://host.docker.internal:$port" -e VUS="$2" -e DURATION="$3" -e FEED_PATH="$4" \
    "$K6_IMAGE" run --quiet --summary-export "/results/$5.json" /scripts/feed-compare.js >/dev/null
}

declare -a NAMES=(feed hot)
declare -a PATHS=("/api/v1/discovery?limit=20" "/api/v1/discovery/popular?limit=20")
for index in 0 1; do
  ids() { curl -fsS "http://127.0.0.1:$1${PATHS[$index]}" | jq -c '[.items[].id]'; }
  [[ "$(ids 8091)" == "$(ids 8092)" ]] || { echo "${NAMES[$index]}: the builds return different items" >&2; exit 1; }
  for version in before after; do load "$version" 4 8s "${PATHS[$index]}" warmup; done
  for vus in $VUS_LIST; do
    # Before, after, after, before: a slow drift of the machine affects both alike.
    round=0
    for version in before after after before; do
      round=$((round + 1))
      load "$version" "$vus" "$DURATION" "${PATHS[$index]}" "${NAMES[$index]}-vu$vus-$round-$version"
    done
  done
done
rm -f "$OUT_DIR/warmup.json"

{
  printf 'list\tvus\tround\tversion\trequests_per_second\tp50_ms\tp95_ms\tp99_ms\tfailed\n'
  for file in "$OUT_DIR"/*-vu*.json; do
    name="$(basename "$file" .json)"
    jq -r --arg name "$name" '
      ($name | capture("^(?<l>[a-z]+)-vu(?<v>[0-9]+)-(?<r>[0-9])-(?<b>[a-z]+)$")) as $n
      | [$n.l, $n.v, $n.r, $n.b, .metrics.http_reqs.rate, .metrics.http_req_duration.med,
         .metrics.http_req_duration["p(95)"], .metrics.http_req_duration["p(99)"],
         .metrics.http_req_failed.value]
      | map(if type == "number" then (. * 100 | round / 100) else . end) | @tsv' "$file"
  done
} | tee "$OUT_DIR/results.tsv"
{
  echo "measured_at=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "java_options=$JAVA_OPTIONS"
  echo "java=$(java -version 2>&1 | sed -n 2p)"
  echo "host=$(uname -sm), $(getconf _NPROCESSORS_ONLN) cores"
  echo "database=$(docker exec "$DB" postgres --version), 4 CPUs, 2 GB, $(docker image inspect postgis/postgis:18-3.6 --format '{{.Architecture}}') image"
  echo "k6=$K6_IMAGE, closed model, no pacing, $DURATION per run"
  for version in before after; do
    echo "${version}_rows=$(sql -d "perf_$version" -Atc "SELECT (SELECT count(*) FROM publication) || ' publications, ' || (SELECT count(*) FROM engagement_reaction) || ' likes'")"
  done
} | tee "$OUT_DIR/conditions.txt"
