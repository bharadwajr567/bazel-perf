package com.perf.order.perf;

import io.gatling.javaapi.core.*;
import io.gatling.javaapi.http.*;
import java.time.Duration;
import java.util.concurrent.atomic.*;

import static io.gatling.javaapi.core.CoreDsl.*;
import static io.gatling.javaapi.http.HttpDsl.*;

/**
 * Gatling load simulation for Order Service.
 *
 * Run modes (controlled via system properties):
 *   -Dgatling.mode=smoke       — quick sanity (10 users, 30s)
 *   -Dgatling.mode=load        — sustained load (100 users, 5min)
 *   -Dgatling.mode=stress      — ramp to breaking point (500 users)
 *   -Dgatling.mode=soak        — endurance (50 users, 60min)
 */
public class OrderLoadSimulation extends Simulation {

    private static final String BASE_URL =
        System.getProperty("target.url", "http://localhost:8080");

    private static final String MODE =
        System.getProperty("gatling.mode", "smoke");

    private static final AtomicInteger customerCounter = new AtomicInteger(1);

    // ---- HTTP Protocol ----
    private final HttpProtocolBuilder httpProtocol = http
        .baseUrl(BASE_URL)
        .acceptHeader("application/json")
        .contentTypeHeader("application/json")
        .acceptEncodingHeader("gzip, deflate")
        .userAgentHeader("Gatling/PerfTest")
        .connectionHeader("keep-alive")
        .shareConnections()
        .maxConnectionsPerHost(50)
        .warmUp(BASE_URL + "/actuator/health");

    // ---- Feeders ----
    private final FeederBuilder<String> customerFeeder = csv("customers.csv").circular();

    private final FeederBuilder<Object> productFeeder = listFeeder(
        java.util.List.of(
            java.util.Map.of("productId", "PROD-001", "unitPrice", 29.99),
            java.util.Map.of("productId", "PROD-002", "unitPrice", 49.99),
            java.util.Map.of("productId", "PROD-003", "unitPrice", 9.99),
            java.util.Map.of("productId", "PROD-004", "unitPrice", 99.99)
        )
    ).circular();

    // ---- Scenarios ----

    // Scenario 1: Create Order
    private final ScenarioBuilder createOrderScenario = scenario("Create Order")
        .feed(productFeeder)
        .exec(
            http("POST /api/v1/orders")
                .post("/api/v1/orders")
                .body(StringBody(session ->
                    """
                    {
                      "customerId": "customer-%d",
                      "items": [{
                        "productId": "%s",
                        "quantity": %d,
                        "unitPrice": %s
                      }]
                    }
                    """.formatted(
                        customerCounter.getAndIncrement() % 10000,
                        session.getString("productId"),
                        (int)(Math.random() * 5) + 1,
                        session.get("unitPrice")
                    )
                ))
                .check(status().is(201))
                .check(jsonPath("$.id").saveAs("orderId"))
                .check(responseTimeInMillis().lte(2000))
        )
        .pause(Duration.ofMillis(100), Duration.ofMillis(500));

    // Scenario 2: Get Order (read-heavy)
    private final ScenarioBuilder getOrderScenario = scenario("Get Order")
        .exec(
            http("POST /api/v1/orders (seed)")
                .post("/api/v1/orders")
                .body(StringBody("""
                    {"customerId":"seed-customer","items":[{"productId":"PROD-001","quantity":1,"unitPrice":9.99}]}
                    """))
                .check(status().is(201))
                .check(jsonPath("$.id").saveAs("orderId"))
        )
        .repeat(10).on(
            exec(
                http("GET /api/v1/orders/{id}")
                    .get("/api/v1/orders/#{orderId}")
                    .check(status().is(200))
                    .check(responseTimeInMillis().lte(200))
            ).pause(50)
        );

    // Scenario 3: Mixed read/write workload
    private final ScenarioBuilder mixedScenario = scenario("Mixed Workload")
        .feed(productFeeder)
        .exec(
            http("Create Order")
                .post("/api/v1/orders")
                .body(StringBody(session ->
                    """
                    {"customerId":"mixed-%d","items":[{"productId":"%s","quantity":2,"unitPrice":19.99}]}
                    """.formatted(customerCounter.incrementAndGet() % 5000, session.getString("productId"))
                ))
                .check(status().is(201))
                .check(jsonPath("$.id").saveAs("orderId"))
        )
        .pause(200)
        .exec(
            http("Get Created Order")
                .get("/api/v1/orders/#{orderId}")
                .check(status().is(200))
        )
        .pause(100)
        .exec(
            http("List Customer Orders")
                .get(session -> "/api/v1/orders?customerId=mixed-" + (customerCounter.get() % 5000))
                .check(status().is(200))
                .check(responseTimeInMillis().lte(500))
        );

    // ---- Injection profiles based on mode ----
    {
        PopulationBuilder population;

        switch (MODE) {
            case "smoke" -> population = createOrderScenario.injectOpen(
                atOnceUsers(5),
                rampUsers(10).during(Duration.ofSeconds(30))
            ).protocols(httpProtocol);

            case "load" -> population = mixedScenario.injectOpen(
                rampUsers(10).during(Duration.ofSeconds(30)),
                constantUsersPerSec(100).during(Duration.ofMinutes(5))
            ).protocols(httpProtocol);

            case "stress" -> population = mixedScenario.injectOpen(
                rampUsersPerSec(1).to(500).during(Duration.ofMinutes(10)),
                constantUsersPerSec(500).during(Duration.ofMinutes(5))
            ).protocols(httpProtocol);

            case "soak" -> population = mixedScenario.injectOpen(
                rampUsers(50).during(Duration.ofMinutes(2)),
                constantUsersPerSec(50).during(Duration.ofMinutes(60))
            ).protocols(httpProtocol);

            default -> throw new IllegalArgumentException("Unknown mode: " + MODE);
        }

        setUp(population)
            .assertions(
                global().responseTime().percentile(95).lte(2000),
                global().responseTime().percentile(99).lte(5000),
                global().successfulRequests().percent().gte(99.0),
                global().failedRequests().count().lte(100L)
            );
    }
}
