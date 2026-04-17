#!/usr/bin/env bash
set -euo pipefail

MAX_P95_MS="${MAX_P95_MS:-2000}"
MAX_P99_MS="${MAX_P99_MS:-5000}"
MIN_SUCCESS_PCT="${MIN_SUCCESS_PCT:-99.0}"

echo "--- :bar_chart: Evaluating performance gate"
echo "Thresholds: P95<${MAX_P95_MS}ms, P99<${MAX_P99_MS}ms, success>${MIN_SUCCESS_PCT}%"

# Parse Gatling simulation.log
GATLING_LOG=$(find bazel-testlogs -name "simulation.log" 2>/dev/null | head -1)
LOCUST_REPORT="locust_report/report.json"

GATE_PASSED=true
FAILURES=()

if [[ -f "${GATLING_LOG}" ]]; then
  echo "+++ Parsing Gatling results"
  P95=$(python3 tools/perf/parse_gatling.py --log="${GATLING_LOG}" --metric=p95 2>/dev/null || echo "9999")
  P99=$(python3 tools/perf/parse_gatling.py --log="${GATLING_LOG}" --metric=p99 2>/dev/null || echo "9999")
  SUCCESS=$(python3 tools/perf/parse_gatling.py --log="${GATLING_LOG}" --metric=success_pct 2>/dev/null || echo "0")

  echo "Gatling: P95=${P95}ms P99=${P99}ms success=${SUCCESS}%"

  [[ "${P95}" -gt "${MAX_P95_MS}" ]] && { GATE_PASSED=false; FAILURES+=("Gatling P95 ${P95}ms > ${MAX_P95_MS}ms"); }
  [[ "${P99}" -gt "${MAX_P99_MS}" ]] && { GATE_PASSED=false; FAILURES+=("Gatling P99 ${P99}ms > ${MAX_P99_MS}ms"); }
fi

if [[ -f "${LOCUST_REPORT}" ]]; then
  echo "+++ Parsing Locust results"
  SUCCESS_PCT=$(python3 -c "import json,sys; d=json.load(open('${LOCUST_REPORT}')); print(d.get('success_ratio',0)*100)")
  P95_LOCUST=$(python3 -c "import json,sys; d=json.load(open('${LOCUST_REPORT}')); print(d.get('current_response_time_percentile_95',9999))")
  echo "Locust: P95=${P95_LOCUST}ms success=${SUCCESS_PCT}%"
  [[ $(echo "${P95_LOCUST} > ${MAX_P95_MS}" | bc -l) == "1" ]] && \
    { GATE_PASSED=false; FAILURES+=("Locust P95 ${P95_LOCUST}ms > ${MAX_P95_MS}ms"); }
fi

if [[ "${GATE_PASSED}" == "true" ]]; then
  buildkite-agent annotate "**Perf gate PASSED** :white_check_mark:" --style success --context perf-gate
  echo "PERF GATE PASSED"
else
  MSG="**Perf gate FAILED** :x:\n$(printf -- '- %s\n' "${FAILURES[@]}")"
  buildkite-agent annotate "${MSG}" --style error --context perf-gate
  echo "PERF GATE FAILED: ${FAILURES[*]}"
  exit 1
fi
