#!/usr/bin/env bash
set -euo pipefail

IMAGE_TAG="${IMAGE_TAG:-${BUILDKITE_COMMIT:0:12}}"
REGISTRY="${REGISTRY:-registry.internal}"

echo "--- :docker: Building images (tag: ${IMAGE_TAG})"

declare -A SERVICES=(
  ["order-service"]="//services/order-service:order_service_image"
  ["inventory-service"]="//services/inventory-service:inventory_service_image"
  ["analytics-service"]="//services/analytics-service:analytics_service_image"
  ["gateway-service"]="//services/gateway-service:gateway_service_image"
)

> .image_tags.env

for svc in "${!SERVICES[@]}"; do
  target="${SERVICES[$svc]}"
  image="${REGISTRY}/${svc}:${IMAGE_TAG}"

  echo "+++ Building ${svc}"
  bazel run ${BAZEL_FLAGS} "${target}" -- \
    --tag "${image}" \
    --push 2>&1 | buildkite-agent annotate --style info --context "docker-${svc}"

  echo "export ${svc//-/_}_IMAGE=${image}" >> .image_tags.env
  echo "Published: ${image}"
done

cat .image_tags.env
