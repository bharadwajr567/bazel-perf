from pydantic import BaseModel, Field
from typing import List, Optional
from datetime import datetime
from decimal import Decimal


class TimeSeriesPoint(BaseModel):
    timestamp: datetime
    value: float


class TimeSeriesResponse(BaseModel):
    series: List[TimeSeriesPoint]
    granularity: str
    from_date: datetime
    to_date: datetime


class RevenueMetrics(BaseModel):
    total_revenue: Decimal
    average_order_value: Decimal
    revenue_growth_pct: Optional[float]
    time_series: List[TimeSeriesPoint]
    currency: str = "USD"


class OrderVolumeMetrics(BaseModel):
    total_orders: int
    pending_orders: int
    confirmed_orders: int
    shipped_orders: int
    delivered_orders: int
    cancelled_orders: int
    cancellation_rate_pct: float
    avg_fulfillment_hours: Optional[float]
    time_series: List[TimeSeriesPoint]


class ProductStat(BaseModel):
    product_id: str
    total_quantity: int
    total_revenue: Decimal
    order_count: int


class TopProductsResponse(BaseModel):
    products: List[ProductStat]
    from_date: datetime


class CustomerMetrics(BaseModel):
    customer_id: str
    total_orders: int
    total_spent: Decimal
    average_order_value: Decimal
    first_order_date: Optional[datetime]
    last_order_date: Optional[datetime]
    favourite_product: Optional[str]
    lifetime_value_tier: str  # BRONZE | SILVER | GOLD | PLATINUM
