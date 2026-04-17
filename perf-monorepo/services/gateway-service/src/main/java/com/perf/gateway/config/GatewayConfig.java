package com.perf.gateway.config;

import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.time.Duration;

@Configuration
public class GatewayConfig {

    @Bean
    public RouteLocator customRouteLocator(RouteLocatorBuilder builder) {
        return builder.routes()

            // Order Service
            .route("order-service", r -> r
                .path("/api/v1/orders/**")
                .filters(f -> f
                    .circuitBreaker(c -> c
                        .setName("orderServiceCB")
                        .setFallbackUri("forward:/fallback/orders"))
                    .retry(config -> config
                        .setRetries(3)
                        .setBackoff(Duration.ofMillis(50), Duration.ofMillis(500), 2, true))
                    .requestRateLimiter(config -> config
                        .setRateLimiter(redisRateLimiter())
                        .setKeyResolver(userKeyResolver()))
                    .addRequestHeader("X-Gateway-Source", "api-gateway")
                    .addRequestHeader("X-Request-Id", "#{T(java.util.UUID).randomUUID().toString()}")
                    .preserveHostHeader())
                .uri("lb://order-service"))

            // Inventory Service (Go)
            .route("inventory-service", r -> r
                .path("/api/v1/inventory/**")
                .filters(f -> f
                    .circuitBreaker(c -> c.setName("inventoryCB"))
                    .addRequestHeader("X-Gateway-Source", "api-gateway"))
                .uri("lb://inventory-service"))

            // Analytics Service (Python)
            .route("analytics-service", r -> r
                .path("/api/v1/analytics/**")
                .filters(f -> f
                    .circuitBreaker(c -> c.setName("analyticsCB"))
                    .requestRateLimiter(config -> config
                        .setRateLimiter(analyticsRateLimiter())))
                .uri("lb://analytics-service"))

            .build();
    }

    @Bean
    public org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter redisRateLimiter() {
        return new org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter(100, 200, 1);
    }

    @Bean
    public org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter analyticsRateLimiter() {
        return new org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter(50, 100, 1);
    }

    @Bean
    public org.springframework.cloud.gateway.filter.ratelimit.KeyResolver userKeyResolver() {
        return exchange -> reactor.core.publisher.Mono.justOrEmpty(
            exchange.getRequest().getHeaders().getFirst("X-User-Id")
        ).defaultIfEmpty("anonymous");
    }
}
