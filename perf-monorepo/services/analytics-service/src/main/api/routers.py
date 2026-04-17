from fastapi import APIRouter, Depends, HTTPException, Query
from typing import Optional
from datetime import datetime, timedelta
from ..services.analytics_service import AnalyticsService
from ..models.schemas import (
    RevenueMetrics, OrderVolumeMetrics, TopProductsResponse,
    CustomerMetrics, TimeSeriesResponse
)

health_router = APIRouter()
analytics_router = APIRouter()


def get_analytics_service(request) -> AnalyticsService:
    return request.app.state.analytics_service


@health_router.get("")
async def health():
    return {"status": "UP", "service": "analytics-service"}


@analytics_router.get("/revenue", response_model=RevenueMetrics)
async def get_revenue_metrics(
    from_date: Optional[datetime] = Query(default=None),
    to_date: Optional[datetime] = Query(default=None),
    granularity: str = Query(default="day", regex="^(hour|day|week|month)$"),
    svc: AnalyticsService = Depends(get_analytics_service),
):
    """Revenue aggregation with configurable time granularity."""
    if not from_date:
        from_date = datetime.utcnow() - timedelta(days=30)
    if not to_date:
        to_date = datetime.utcnow()
    return await svc.get_revenue_metrics(from_date, to_date, granularity)


@analytics_router.get("/volume", response_model=OrderVolumeMetrics)
async def get_order_volume(
    from_date: Optional[datetime] = Query(default=None),
    to_date: Optional[datetime] = Query(default=None),
    svc: AnalyticsService = Depends(get_analytics_service),
):
    if not from_date:
        from_date = datetime.utcnow() - timedelta(days=7)
    if not to_date:
        to_date = datetime.utcnow()
    return await svc.get_order_volume(from_date, to_date)


@analytics_router.get("/top-products", response_model=TopProductsResponse)
async def get_top_products(
    limit: int = Query(default=10, ge=1, le=100),
    from_date: Optional[datetime] = Query(default=None),
    svc: AnalyticsService = Depends(get_analytics_service),
):
    if not from_date:
        from_date = datetime.utcnow() - timedelta(days=30)
    return await svc.get_top_products(from_date, limit)


@analytics_router.get("/customers/{customer_id}", response_model=CustomerMetrics)
async def get_customer_metrics(
    customer_id: str,
    svc: AnalyticsService = Depends(get_analytics_service),
):
    result = await svc.get_customer_metrics(customer_id)
    if not result:
        raise HTTPException(status_code=404, detail=f"Customer {customer_id} not found")
    return result
