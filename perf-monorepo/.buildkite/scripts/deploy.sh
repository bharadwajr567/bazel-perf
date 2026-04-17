#!/usr/bin/env bash
set -euo pipefail

ENVIRONMENT="${1:-staging}"
IMAGE_TAG="${IMAGE_TAG:-${BUILDKITE_COMMIT:0:12}}"
REGISTRY="${REGISTRY:-registry.internal}"

echo "--- :kubernetes: Deploying to ${ENVIRONMENT} (tag: ${IMAGE_TAG})"

source .image_tags.env 2>/dev/null || true

SERVICES=(order-service inventory-service analytics-service gateway-service)

for svc in "${SERVICES[@]}"; do
  echo "+++ Rolling deploy: ${svc} -> ${ENVIRONMENT}"
  kubectl set image deployment/${svc} \
    ${svc}="${REGISTRY}/${svc}:${IMAGE_TAG}" \
    --namespace="${ENVIRONMENT}" \
    --record

  # Wait for rollout with timeout
  kubectl rollout status deployment/${svc} \
    --namespace="${ENVIRONMENT}" \
    --timeout=5m

  # Smoke test
  ENDPOINT=$(kubectl get svc ${svc} -n ${ENVIRONMENT} -o jsonpath='{.status.loadBalancer.ingress[0].ip}')
  HTTP_STATUS=$(curl -sf -o /dev/null -w "%{http_code}" \
    "http://${ENDPOINT}/actuator/health" || echo "000")

  if [[ "${HTTP_STATUS}" != "200" ]]; then
    echo "Smoke test FAILED for ${svc} in ${ENVIRONMENT} (HTTP ${HTTP_STATUS})"
    kubectl rollout undo deployment/${svc} --namespace="${ENVIRONMENT}"
    exit 1
  fi
  echo "${svc} healthy in ${ENVIRONMENT}"
done

buildkite-agent annotate \
  "Deployed to **${ENVIRONMENT}**: tag \`${IMAGE_TAG}\`" \
  --style success --context "deploy-${ENVIRONMENT}"
