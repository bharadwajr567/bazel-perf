#!/usr/bin/env bash
set -euo pipefail

echo "--- :bazel: Computing affected targets from diff"

BASE_BRANCH="${BUILDKITE_PULL_REQUEST_BASE_BRANCH:-main}"
HEAD="${BUILDKITE_COMMIT:-HEAD}"

# Get changed files
CHANGED_FILES=$(git diff --name-only "origin/${BASE_BRANCH}...${HEAD}" 2>/dev/null || \
                git diff --name-only HEAD~1 HEAD)

echo "Changed files:"
echo "${CHANGED_FILES}"

if [[ -z "${CHANGED_FILES}" ]]; then
  echo "No changes detected — building all targets"
  echo "//..." > .affected_targets.txt
  echo "order-service inventory-service analytics-service gateway-service" > .affected_services.txt
  exit 0
fi

# Use bazel-diff to compute affected targets
bazel run //tools/bazel:bazel_diff -- \
  generate-hashes \
  --workspace="$(pwd)" \
  --bazel-path="$(which bazel)" \
  -o /tmp/hashes_final.json 2>/dev/null || true

# Fallback: use bazel query rdeps
CHANGED_TARGETS=""
for f in ${CHANGED_FILES}; do
  if [[ -f "$f" ]]; then
    # Try to resolve file to bazel target
    PKG=$(dirname "$f")
    while [[ "$PKG" != "." && "$PKG" != "/" ]]; do
      if [[ -f "${PKG}/BUILD.bazel" || -f "${PKG}/BUILD" ]]; then
        CHANGED_TARGETS="${CHANGED_TARGETS} //${PKG}:all"
        break
      fi
      PKG=$(dirname "$PKG")
    done
  fi
done

if [[ -z "${CHANGED_TARGETS}" ]]; then
  echo "//..." > .affected_targets.txt
else
  # Compute reverse deps
  bazel query "rdeps(//..., set(${CHANGED_TARGETS}))" \
    --output=label 2>/dev/null > .affected_targets.txt || echo "//..." > .affected_targets.txt
fi

# Determine affected services
AFFECTED_SERVICES=""
for svc in order-service inventory-service analytics-service gateway-service; do
  if grep -q "services/${svc}" .affected_targets.txt 2>/dev/null; then
    AFFECTED_SERVICES="${AFFECTED_SERVICES} ${svc}"
  fi
done

echo "${AFFECTED_SERVICES:-all}" > .affected_services.txt

echo "Affected targets:"
cat .affected_targets.txt
echo ""
echo "Affected services: $(cat .affected_services.txt)"

# Export for downstream steps
buildkite-agent meta-data set "affected_services" "$(cat .affected_services.txt)"
buildkite-agent meta-data set "affected_targets" "$(cat .affected_targets.txt)"
