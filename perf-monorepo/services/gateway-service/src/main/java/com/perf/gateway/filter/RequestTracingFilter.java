package com.perf.gateway.filter;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import java.time.Instant;
import java.util.UUID;

@Component
@Slf4j
@RequiredArgsConstructor
public class RequestTracingFilter implements GlobalFilter, Ordered {

    private final MeterRegistry meterRegistry;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String requestId = UUID.randomUUID().toString();
        Instant start = Instant.now();

        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
            .header("X-Request-Id", requestId)
            .header("X-Request-Start", String.valueOf(start.toEpochMilli()))
            .build();

        return chain.filter(exchange.mutate().request(mutatedRequest).build())
            .doFinally(signal -> {
                long durationMs = Instant.now().toEpochMilli() - start.toEpochMilli();
                String route = exchange.getRequest().getPath().value();
                int status = exchange.getResponse().getStatusCode() != null
                    ? exchange.getResponse().getStatusCode().value() : 0;

                meterRegistry.timer("gateway.request.duration",
                    "route", route,
                    "status", String.valueOf(status)
                ).record(java.time.Duration.ofMillis(durationMs));

                log.debug("requestId={} route={} status={} duration={}ms",
                    requestId, route, status, durationMs);
            });
    }

    @Override
    public int getOrder() { return -100; }
}
