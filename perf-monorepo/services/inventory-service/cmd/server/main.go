package main

import (
	"context"
	"fmt"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/perf/monorepo/inventory/internal/handler"
	"github.com/perf/monorepo/inventory/internal/middleware"
	"github.com/perf/monorepo/inventory/internal/repository"
	"github.com/perf/monorepo/inventory/internal/service"
	"github.com/perf/monorepo/inventory/pkg/config"
	"github.com/perf/monorepo/inventory/pkg/telemetry"
	"github.com/prometheus/client_golang/prometheus/promhttp"
	"go.uber.org/zap"
)

func main() {
	cfg := config.Load()

	logger, _ := zap.NewProduction()
	if cfg.Debug {
		logger, _ = zap.NewDevelopment()
	}
	defer logger.Sync()

	// Init telemetry
	tp, err := telemetry.InitTracer(cfg.ServiceName, cfg.OtelEndpoint)
	if err != nil {
		logger.Fatal("failed to init tracer", zap.Error(err))
	}
	defer tp.Shutdown(context.Background())

	// Init repository
	repo, err := repository.NewPostgresRepository(cfg.DatabaseURL, logger)
	if err != nil {
		logger.Fatal("failed to connect to database", zap.Error(err))
	}
	defer repo.Close()

	// Init service and handler
	svc := service.NewInventoryService(repo, logger)
	h := handler.NewInventoryHandler(svc, logger)

	// Router
	if !cfg.Debug {
		gin.SetMode(gin.ReleaseMode)
	}
	router := gin.New()
	router.Use(
		middleware.RequestLogger(logger),
		middleware.Metrics(),
		middleware.Tracing(tp),
		middleware.Recovery(logger),
	)

	// Routes
	v1 := router.Group("/api/v1")
	{
		inv := v1.Group("/inventory")
		inv.GET("/health", h.Health)
		inv.POST("/check", h.CheckStock)
		inv.POST("/reserve", h.ReserveStock)
		inv.POST("/release", h.ReleaseStock)
		inv.GET("/:productId", h.GetStockItem)
		inv.GET("/", h.ListStockItems)
	}
	router.GET("/metrics", gin.WrapH(promhttp.Handler()))

	srv := &http.Server{
		Addr:         fmt.Sprintf(":%d", cfg.Port),
		Handler:      router,
		ReadTimeout:  10 * time.Second,
		WriteTimeout: 30 * time.Second,
		IdleTimeout:  120 * time.Second,
	}

	// Graceful shutdown
	quit := make(chan os.Signal, 1)
	signal.Notify(quit, syscall.SIGINT, syscall.SIGTERM)

	go func() {
		logger.Info("inventory service starting", zap.Int("port", cfg.Port))
		if err := srv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			logger.Fatal("server error", zap.Error(err))
		}
	}()

	<-quit
	logger.Info("shutting down gracefully...")
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	if err := srv.Shutdown(ctx); err != nil {
		logger.Fatal("forced shutdown", zap.Error(err))
	}
	logger.Info("server stopped")
}
