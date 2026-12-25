#!/usr/bin/env bash
set -Eeuo pipefail

REPO="${GITHUB_REPOSITORY:-answndud/townpet-springboot}"
BRANCH="main"
DEPLOY="false"

usage() {
  cat <<'EOF'
Usage:
  ./scripts/release-netcup.sh --publish-only
  ./scripts/release-netcup.sh --deploy

The script verifies the local main branch and origin/main before dispatching
the release workflow. Release promotes images from the successful main CI run
for this exact commit; it does not rebuild or rerun the backend gate.
EOF
}

case "${1:-}" in
  --publish-only) DEPLOY="false" ;;
  --deploy) DEPLOY="true" ;;
  --help|-h) usage; exit 0 ;;
  *) usage >&2; exit 2 ;;
esac

command -v gh >/dev/null || { echo "gh CLI is required" >&2; exit 1; }
command -v git >/dev/null || { echo "git is required" >&2; exit 1; }

[[ "$(git branch --show-current)" == "$BRANCH" ]] || {
  echo "release must be started from $BRANCH" >&2
  exit 1
}
[[ -z "$(git status --porcelain)" ]] || {
  echo "working tree is not clean; commit or stash changes before release" >&2
  exit 1
}

git fetch origin "$BRANCH" --quiet
head_sha="$(git rev-parse HEAD)"
origin_sha="$(git rev-parse "origin/$BRANCH")"
[[ "$head_sha" == "$origin_sha" ]] || {
  echo "local $BRANCH is not synchronized with origin/$BRANCH" >&2
  echo "local=$head_sha origin=$origin_sha" >&2
  exit 1
}

# CI skips a push that changes only documents, so the newest run may be for an earlier commit.
read -r ci_run_id ci_sha <<<"$(gh run list \
  --repo "$REPO" \
  --workflow ci.yml \
  --branch "$BRANCH" \
  --event push \
  --status success \
  --limit 1 \
  --json databaseId,headSha \
  --jq '.[0] // empty | "\(.databaseId) \(.headSha)"')"
if [[ -n "$ci_sha" ]] && ! git diff --quiet "$ci_sha" "$head_sha" -- . ':!*.md' ':!portfolio'; then
  ci_run_id=""
fi

[[ "$ci_run_id" =~ ^[0-9]+$ ]] || {
  echo "no successful main CI run is available for $head_sha; wait for CI before release" >&2
  exit 1
}

echo "dispatching release.yml (deploy=$DEPLOY, source_ci_run=$ci_run_id)"
gh workflow run release.yml \
  --repo "$REPO" \
  --ref "$BRANCH" \
  -f "ci_run_id=$ci_run_id" \
  -f "deploy=$DEPLOY" >/dev/null

release_run_id=""
for _ in {1..15}; do
  release_run_id="$(gh run list \
    --repo "$REPO" \
    --workflow release.yml \
    --branch "$BRANCH" \
    --commit "$head_sha" \
    --event workflow_dispatch \
    --limit 1 \
    --json databaseId \
    --jq '.[0].databaseId // empty')"
  [[ -n "$release_run_id" ]] && break
  sleep 2
done

[[ "$release_run_id" =~ ^[0-9]+$ ]] || {
  echo "release workflow was dispatched but its run id was not returned" >&2
  exit 1
}

echo "watching release run $release_run_id"
gh run watch "$release_run_id" --repo "$REPO" --exit-status
echo "release completed: $release_run_id"
