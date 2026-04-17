"""
Locust performance test for Analytics Service.
Run:  locust -f locustfile.py --host=http://localhost:8082 --headless -u 100 -r 10 -t 5m
"""
import random
from datetime import datetime, timedelta
from locust import HttpUser, task, between, events
from locust.env import Environment
import logging

logger = logging.getLogger(__name__)

CUSTOMER_IDS = [f"customer-{i:05d}" for i in range(1, 10001)]


class AnalyticsUser(HttpUser):
    """Simulates a dashboard user querying analytics."""
    wait_time = between(0.5, 2.0)
    weight = 3  # 3x more read traffic than write

    @task(5)
    def get_revenue_daily(self):
        from_date = (datetime.utcnow() - timedelta(days=30)).isoformat()
        to_date = datetime.utcnow().isoformat()
        self.client.get(
            "/api/v1/analytics/revenue",
            params={"from_date": from_date, "to_date": to_date, "granularity": "day"},
            name="/analytics/revenue[day]",
        )

    @task(3)
    def get_order_volume(self):
        from_date = (datetime.utcnow() - timedelta(days=7)).isoformat()
        self.client.get(
            "/api/v1/analytics/volume",
            params={"from_date": from_date},
            name="/analytics/volume",
        )

    @task(2)
    def get_top_products(self):
        self.client.get(
            "/api/v1/analytics/top-products",
            params={"limit": random.choice([10, 25, 50])},
            name="/analytics/top-products",
        )

    @task(1)
    def get_customer_metrics(self):
        customer_id = random.choice(CUSTOMER_IDS)
        self.client.get(
            f"/api/v1/analytics/customers/{customer_id}",
            name="/analytics/customers/[id]",
        )

    @task(4)
    def get_revenue_hourly(self):
        from_date = (datetime.utcnow() - timedelta(hours=24)).isoformat()
        self.client.get(
            "/api/v1/analytics/revenue",
            params={"from_date": from_date, "granularity": "hour"},
            name="/analytics/revenue[hour]",
        )


class HighLoadAnalyticsUser(AnalyticsUser):
    """Simulates burst traffic — heavier concurrency pattern."""
    wait_time = between(0.1, 0.5)
    weight = 1


@events.test_start.add_listener
def on_test_start(environment: Environment, **kwargs):
    logger.info("Locust test started — target: %s", environment.host)


@events.test_stop.add_listener
def on_test_stop(environment: Environment, **kwargs):
    stats = environment.stats
    logger.info(
        "Test complete — RPS: %.1f, P95: %dms, P99: %dms, failures: %d",
        stats.total.current_rps,
        stats.total.get_response_time_percentile(0.95),
        stats.total.get_response_time_percentile(0.99),
        stats.total.num_failures,
    )
