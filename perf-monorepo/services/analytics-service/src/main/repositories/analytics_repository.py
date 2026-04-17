"""Read-only repository against the orders read replica (asyncpg)."""
import asyncpg
import logging
from datetime import datetime
from typing import List, Dict, Any, Optional

logger = logging.getLogger(__name__)


class AnalyticsRepository:
    def __init__(self, database_url: str):
        self.database_url = database_url
        self._pool: Optional[asyncpg.Pool] = None

    async def connect(self):
        self._pool = await asyncpg.create_pool(
            self.database_url,
            min_size=5,
            max_size=20,
            command_timeout=30,
        )
        logger.info("database pool established")

    async def disconnect(self):
        if self._pool:
            await self._pool.close()

    async def fetch_revenue_timeseries(
        self, from_date: datetime, to_date: datetime, granularity: str
    ) -> List[Dict[str, Any]]:
        trunc_map = {"hour": "hour", "day": "day", "week": "week", "month": "month"}
        trunc = trunc_map.get(granularity, "day")
        async with self._pool.acquire() as conn:
            rows = await conn.fetch(
                f"""
                SELECT
                    date_trunc($1, created_at) AS bucket,
                    SUM(total_amount)          AS revenue,
                    COUNT(*)                   AS order_count
                FROM orders
                WHERE created_at BETWEEN $2 AND $3
                  AND status != 'CANCELLED'
                GROUP BY bucket
                ORDER BY bucket
                """,
                trunc, from_date, to_date,
            )
        return [dict(r) for r in rows]

    async def fetch_order_status_counts(
        self, from_date: datetime, to_date: datetime
    ) -> List[Dict[str, Any]]:
        async with self._pool.acquire() as conn:
            rows = await conn.fetch(
                """
                SELECT status, COUNT(*) AS count
                FROM orders
                WHERE created_at BETWEEN $1 AND $2
                GROUP BY status
                """,
                from_date, to_date,
            )
        return [dict(r) for r in rows]

    async def fetch_volume_timeseries(
        self, from_date: datetime, to_date: datetime
    ) -> List[Dict[str, Any]]:
        async with self._pool.acquire() as conn:
            rows = await conn.fetch(
                """
                SELECT date_trunc('day', created_at) AS bucket, COUNT(*) AS count
                FROM orders
                WHERE created_at BETWEEN $1 AND $2
                GROUP BY bucket ORDER BY bucket
                """,
                from_date, to_date,
            )
        return [dict(r) for r in rows]

    async def fetch_avg_fulfillment_hours(
        self, from_date: datetime, to_date: datetime
    ) -> Optional[float]:
        async with self._pool.acquire() as conn:
            row = await conn.fetchrow(
                """
                SELECT AVG(EXTRACT(EPOCH FROM (updated_at - created_at)) / 3600) AS avg_hours
                FROM orders
                WHERE status = 'DELIVERED'
                  AND created_at BETWEEN $1 AND $2
                """,
                from_date, to_date,
            )
        return float(row["avg_hours"]) if row and row["avg_hours"] else None

    async def fetch_top_products(
        self, from_date: datetime, limit: int
    ) -> List[Dict[str, Any]]:
        async with self._pool.acquire() as conn:
            rows = await conn.fetch(
                """
                SELECT
                    oi.product_id,
                    SUM(oi.quantity)                    AS total_qty,
                    SUM(oi.quantity * oi.unit_price)    AS total_revenue,
                    COUNT(DISTINCT oi.order_id)         AS order_count
                FROM order_items oi
                JOIN orders o ON o.id = oi.order_id
                WHERE o.created_at >= $1 AND o.status != 'CANCELLED'
                GROUP BY oi.product_id
                ORDER BY total_revenue DESC
                LIMIT $2
                """,
                from_date, limit,
            )
        return [dict(r) for r in rows]

    async def fetch_customer_stats(self, customer_id: str) -> Optional[Dict[str, Any]]:
        async with self._pool.acquire() as conn:
            row = await conn.fetchrow(
                """
                SELECT
                    COUNT(*)          AS total_orders,
                    SUM(total_amount) AS total_spent,
                    MIN(created_at)   AS first_order,
                    MAX(created_at)   AS last_order
                FROM orders
                WHERE customer_id = $1 AND status != 'CANCELLED'
                """,
                customer_id,
            )
            if not row or row["total_orders"] == 0:
                return None
            result = dict(row)
            # Favourite product
            fav = await conn.fetchrow(
                """
                SELECT oi.product_id
                FROM order_items oi
                JOIN orders o ON o.id = oi.order_id
                WHERE o.customer_id = $1
                GROUP BY oi.product_id
                ORDER BY SUM(oi.quantity) DESC
                LIMIT 1
                """,
                customer_id,
            )
            result["favourite_product"] = fav["product_id"] if fav else None
        return result

    async def fetch_total_revenue(self, from_date: datetime, to_date: datetime) -> float:
        async with self._pool.acquire() as conn:
            row = await conn.fetchrow(
                "SELECT COALESCE(SUM(total_amount), 0) AS total FROM orders "
                "WHERE created_at BETWEEN $1 AND $2 AND status != 'CANCELLED'",
                from_date, to_date,
            )
        return float(row["total"]) if row else 0.0
