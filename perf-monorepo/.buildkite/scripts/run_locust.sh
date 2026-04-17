#!/usr/bin/env bash
set -euo pipefail

HOST=""
USERS=100
SPAWN_RATE=10
RUN_TIME="5m"

while [[ $# -gt 0 ]]; do
  case $1 in
    --host=*) HOST="${1#*=}" ;;
    --users=*) USERS="${1#*=}" ;;
    --spawn-rate=*) SPAWN_RATE="${1#*=}" ;;
    --run-time=*) RUN_TIME="${1#*=}" ;;
    *) echo "Unknown arg: $1"; exit 1 ;;
  esac
  shift
done

mkdir -p locust_report

echo "+++ Running Locust: ${USERS} users @ ${HOST} for ${RUN_TIME}"

bazel run //services/analytics-service:locust_runner -- \
  --host="${HOST}" \
  --headless \
  --users="${USERS}" \
  --spawn-rate="${SPAWN_RATE}" \
  --run-time="${RUN_TIME}" \
  --html=locust_report/report.html \
  --json

echo "Locust complete. Report: locust_report/"
