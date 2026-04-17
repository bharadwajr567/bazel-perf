package com.perf.order.client;

import com.perf.order.dto.StockCheckRequest;
import com.perf.order.dto.StockCheckResponse;
import io.micrometer.core.annotation.Timed;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import java.util.List;

@Component
@Slf4j
@RequiredArgsConstructor
public class InventoryClient {

    private final RestTemplate restTemplate;
    private final MeterRegistry meterRegistry;

    @Value("${services.inventory.base-url}")
    private String inventoryBaseUrl;

    @Timed(value = "inventory.client.check_stock", description = "Time to check stock")
    @Retryable(maxAttempts = 3, backoff = @Backoff(delay = 100, multiplier = 2))
    public StockCheckResponse checkStock(List<String> productIds) {
        log.debug("Checking stock for {} products", productIds.size());
        var request = StockCheckRequest.builder().productIds(productIds).build();
        var response = restTemplate.postForEntity(
            inventoryBaseUrl + "/api/v1/inventory/check",
            request,
            StockCheckResponse.class
        );
        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            meterRegistry.counter("inventory.client.errors").increment();
            throw new RuntimeException("Inventory check failed: " + response.getStatusCode());
        }
        return response.getBody();
    }

    @Timed(value = "inventory.client.reserve_stock")
    @Retryable(maxAttempts = 2, backoff = @Backoff(delay = 50))
    public boolean reserveStock(String orderId, List<StockCheckRequest.StockItem> items) {
        log.debug("Reserving stock for order {}", orderId);
        var body = new org.springframework.util.LinkedMultiValueMap<String, Object>();
        try {
            restTemplate.postForEntity(
                inventoryBaseUrl + "/api/v1/inventory/reserve",
                new ReserveRequest(orderId, items),
                Void.class
            );
            return true;
        } catch (Exception e) {
            log.error("Failed to reserve stock for order {}: {}", orderId, e.getMessage());
            meterRegistry.counter("inventory.client.reserve.errors").increment();
            return false;
        }
    }

    public record ReserveRequest(String orderId, List<StockCheckRequest.StockItem> items) {}
}
