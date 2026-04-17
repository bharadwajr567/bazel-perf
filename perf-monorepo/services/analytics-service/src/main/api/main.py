"""
Analytics Service - FastAPI
Consumes order events, computes aggregates, exposes metrics.
"""
from contextlib import asynccontextmanager
from fastapi import FastAPI, Depends, HTTPException, Query
from fastapi.middleware.cors import CORSMiddleware
from prometheus_fastapi_instrumentator import Instrumentator
from opentelemetry.instrumentation.fastapi import FastAPIInstrumentor
import uvicorn
import logging

from .routers import analytics_router, health_router
from ..services.analytics_service import AnalyticsService
from ..repositories.analytics_repository import AnalyticsRepository
from ..config import Settings

logger = logging.getLogger(__name__)

settings = Settings()


@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info("analytics-service starting up")
    repo = AnalyticsRepository(settings.database_url)
    await repo.connect()
    app.state.analytics_service = AnalyticsService(repo)
    yield
    await repo.disconnect()
    logger.info("analytics-service shut down")


app = FastAPI(
    title="Analytics Service",
    version="1.0.0",
    description="Order analytics and aggregations",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["GET"],
    allow_headers=["*"],
)

# Prometheus metrics
Instrumentator(
    should_group_status_codes=True,
    should_ignore_untemplated=True,
    should_respect_env_var=True,
    should_instrument_requests_inprogress=True,
    inprogress_name="analytics_requests_inprogress",
    inprogress_labels=True,
).instrument(app).expose(app, endpoint="/metrics")

# OpenTelemetry
FastAPIInstrumentor.instrument_app(app)

app.include_router(health_router, prefix="/health", tags=["health"])
app.include_router(analytics_router, prefix="/api/v1/analytics", tags=["analytics"])

if __name__ == "__main__":
    uvicorn.run(
        "main:app",
        host="0.0.0.0",
        port=settings.port,
        workers=settings.workers,
        log_level=settings.log_level.lower(),
        access_log=True,
    )
