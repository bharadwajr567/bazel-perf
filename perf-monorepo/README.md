# perf-monorepo

Production-grade polyglot monorepo — Java + Go + Python microservices with Bazel build system and Buildkite CI/CD, purpose-built for performance testing at scale.

## Architecture

```
perf-monorepo/
├── services/
│   ├── order-service/        # Java 17 — Spring Boot 3.2 — REST + JPA
│   ├── inventory-service/    # Go 1.22  — Gin — gRPC-ready
│   ├── analytics-service/    # Python 3.11 — FastAPI — asyncpg
│   └── gateway-service/      # Java 17 — Spring Cloud Gateway
├── libs/
│   ├── common-proto/         # Protobuf definitions (Java + Go generated)
│   ├── java-commons/         # Shared HTTP/metrics/tracing utilities
│   └── go-commons/           # Go middleware packages
├── tools/
│   ├── bazel/                # Annotation processor plugins
│   └── perf/                 # Gatling result parser
├── infra/
│   ├── docker/               # Dockerfiles + docker-compose
│   └── k8s/                  # Kubernetes manifests + HPA
├── .buildkite/
│   ├── pipeline.yaml         # Full 9-stage CI/CD pipeline
│   └── scripts/              # Affected targets, deploy, perf gate
├── MODULE.bazel              # Bzlmod dependency graph
└── .bazelrc                  # Build flags (local / ci / remote / perf)
```

## Services

| Service | Language | Port | Perf Tool |
|---------|----------|------|-----------|
| order-service | Java 17 + Spring Boot | 8080 | Gatling 3.10 |
| inventory-service | Go 1.22 + Gin | 8081 | k6 (extend as needed) |
| analytics-service | Python 3.11 + FastAPI | 8082 | Locust 2.x |
| gateway-service | Java 17 + Spring Cloud | 80 | — |

## Quick start

### Prerequisites
- Bazel 7.1.0 (pinned via `.bazelversion`)
- Docker + Docker Compose
- JDK 17, Go 1.22, Python 3.11

### Local dev (all services via Docker)
```bash
cd infra/docker
docker compose up -d
# order-service  → http://localhost:8080
# analytics      → http://localhost:8082
# gateway        → http://localhost:80
# grafana        → http://localhost:3000  (admin/admin)
# prometheus     → http://localhost:9090
```

### Build individual services
```bash
# Java order service
bazel build //services/order-service:order_service

# Go inventory service
bazel build //services/inventory-service:inventory_service

# Python analytics service
bazel build //services/analytics-service:analytics_service
```

### Run tests
```bash
# All unit tests across all services
bazel test --test_tag_filters=unit //services/...

# Single service unit tests
bazel test //services/order-service:order_unit_tests

# Integration tests (needs Docker)
bazel test --config=integration //services/order-service:order_integration_tests

# Performance test — smoke mode
bazel test --config=perf \
  --test_env=gatling.mode=smoke \
  --test_env=target.url=http://localhost:8080 \
  //services/order-service:order_perf_tests
```

### Run Gatling load test manually
```bash
# Smoke (5 users, 30s)
bazel test --config=perf \
  --test_env=gatling.mode=smoke \
  --test_env=target.url=http://localhost:8080 \
  //services/order-service:order_perf_tests

# Load (100 users, 5min)
bazel test --config=perf \
  --test_env=gatling.mode=load \
  --test_env=target.url=http://order-service.staging.internal \
  //services/order-service:order_perf_tests

# Stress (ramp to 500 users)
bazel test --config=perf \
  --test_env=gatling.mode=stress \
  --test_env=target.url=http://order-service.staging.internal \
  //services/order-service:order_perf_tests
```

### Run Locust analytics test
```bash
cd services/analytics-service
locust -f src/test/perf/locustfile.py \
  --host=http://localhost:8082 \
  --headless -u 100 -r 10 -t 5m
# Or with web UI:
locust -f src/test/perf/locustfile.py --host=http://localhost:8082
# → open http://localhost:8089
```

### Parse Gatling results
```bash
bazel run //tools/perf:parse_gatling -- \
  --log=bazel-testlogs/services/order-service/order_perf_tests/test.log \
  --format=summary
```

## CI/CD — Buildkite pipeline stages

| Stage | Trigger | Description |
|-------|---------|-------------|
| compute-affected | every push | `bazel query rdeps` from git diff |
| lint | per service, if affected | checkstyle / golint / ruff |
| unit-tests | per service, parallel | isolated, ~30s |
| integration-tests | per service, Docker | WireMock stubs, real DB |
| docker-build | post-integration | `bazel run :image` push to registry |
| deploy-staging | every branch | rolling update via kubectl |
| perf-tests | main only (or `RUN_PERF=true`) | Gatling + Locust |
| perf-gate | post perf | P95<2s, P99<5s, success>99% |
| deploy-prod | manual approval | gated on perf gate pass |

## Performance thresholds (production SLOs)

| Metric | Target | Gate |
|--------|--------|------|
| P95 response time | < 500ms | < 2000ms |
| P99 response time | < 1000ms | < 5000ms |
| Success rate | > 99.9% | > 99.0% |
| Throughput | > 1000 RPS | > 500 RPS |
| Error rate | < 0.1% | < 1.0% |

## Bazel remote execution

Configure remote cache + RE in `.bazelrc` or via env:
```bash
export BUILDKITE_REMOTE_CACHE_ADDR=buildbuddy.internal:9092
export BUILDKITE_RE_ADDR=re.internal:9090
bazel build --config=ci //services/...
```

Cache hit rate target: **>85%** for steady-state trunk builds.
