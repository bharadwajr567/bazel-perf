module github.com/perf/monorepo/inventory

go 1.22

require (
    github.com/gin-gonic/gin v1.9.1
    github.com/prometheus/client_golang v1.18.0
    go.opentelemetry.io/otel v1.23.0
    go.opentelemetry.io/otel/trace v1.23.0
    go.opentelemetry.io/otel/exporters/prometheus v0.45.0
    github.com/stretchr/testify v1.8.4
    github.com/jackc/pgx/v5 v5.5.2
    go.uber.org/zap v1.26.0
    github.com/spf13/viper v1.18.2
)
