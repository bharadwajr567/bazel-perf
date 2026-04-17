"""Analytics business logic — aggregates over the orders read replica."""
import logging
from datetime import datetime
from decimal import Decimal
from typing import Optional

from ..repositories.analytics_repository import AnalyticsRepository
from ..models.schemas import (
    RevenueMetrics, OrderVolumeMetrics, TopProductsResponse,
    CustomerMetrics, TimeSeriesPoint, ProductStat
)

logger = logging.getLogger(__name__)


class AnalyticsService:
    def __init__(self, repo: AnalyticsRepository):
        self.repo = repo

    async def get_revenue_metrics(
        self, from_date: datetime, to_date: datetime, granularity: str
    ) -> RevenueMetrics:
        rows = await self.repo.fetch_revenue_timeseries(from_date, to_date, granularity)
        total = sum(r["revenue"] for r in rows)
        count = sum(r["order_count"] for r in rows)
        aov = Decimal(str(total / count)) if count > 0 else Decimal("0")

        series = [
            TimeSeriesPoint(timestamp=r["bucket"], value=float(r["revenue"]))
            for r in rows
        ]
        return RevenueMetrics(
            total_revenue=Decimal(str(total)),
            average_order_value=aov,
            revenue_growth_pct=await self._compute_growth(from_date, to_date),
            time_series=series,
        )

    async def get_order_volume(
        self, from_date: datetime, to_date: datetime
    ) -> OrderVolumeMetrics:
        stats = await self.repo.fetch_order_status_counts(from_date, to_date)
        series = await self.repo.fetch_volume_timeseries(from_date, to_date)

        status_map = {r["status"]: r["count"] for r in stats}
        total = sum(status_map.values())
        cancelled = status_map.get("CANCELLED", 0)

        return OrderVolumeMetrics(
            total_orders=total,
            pending_orders=status_map.get("PENDING", 0),
            confirmed_orders=status_map.get("CONFIRMED", 0),
            shipped_orders=status_map.get("SHIPPED", 0),
            delivered_orders=status_map.get("DELIVERED", 0),
            cancelled_orders=cancelled,
            cancellation_rate_pct=round(cancelled / total * 100, 2) if total > 0 else 0.0,
            avg_fulfillment_hours=await self.repo.fetch_avg_fulfillment_hours(from_date, to_date),
            time_series=[TimeSeriesPoint(timestamp=r["bucket"], value=r["count"]) for r in series],
        )

    async def get_top_products(self, from_date: datetime, limit: int) -> TopProductsResponse:
        rows = await self.repo.fetch_top_products(from_date, limit)
        return TopProductsResponse(
            products=[
                ProductStat(
                    product_id=r["product_id"],
                    total_quantity=r["total_qty"],
                    total_revenue=Decimal(str(r["total_revenue"])),
                    order_count=r["order_count"],
                )
                for r in rows
            ],
            from_date=from_date,
        )

    async def get_customer_metrics(self, customer_id: str) -> Optional[CustomerMetrics]:
        row = await self.repo.fetch_customer_stats(customer_id)
        if not row:
            return None
        total_spent = Decimal(str(row["total_spent"]))
        aov = total_spent / row["total_orders"] if row["total_orders"] > 0 else Decimal("0")
        tier = self._compute_tier(total_spent)
        return CustomerMetrics(
            customer_id=customer_id,
            total_orders=row["total_orders"],
            total_spent=total_spent,
            average_order_value=aov,
            first_order_date=row.get("first_order"),
            last_order_date=row.get("last_order"),
            favourite_product=row.get("favourite_product"),
            lifetime_value_tier=tier,
        )

    async def _compute_growth(self, from_date: datetime, to_date: datetime) -> Optional[float]:
        duration = to_date - from_date
        prev_from = from_date - duration
        current = await self.repo.fetch_total_revenue(from_date, to_date)
        previous = await self.repo.fetch_total_revenue(prev_from, from_date)
        if previous == 0:
            return None
        return round((current - previous) / previous * 100, 2)

    @staticmethod
    def _compute_tier(total_spent: Decimal) -> str:
        if total_spent >= 10000:
            return "PLATINUM"
        elif total_spent >= 2500:
            return "GOLD"
        elif total_spent >= 500:
            return "SILVER"
        return "BRONZE"
