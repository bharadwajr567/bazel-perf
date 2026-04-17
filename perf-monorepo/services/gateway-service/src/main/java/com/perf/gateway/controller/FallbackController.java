package com.perf.gateway.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;
import java.util.Map;

@RestController
@RequestMapping("/fallback")
public class FallbackController {

    @GetMapping("/orders")
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Mono<Map<String, String>> ordersFallback() {
        return Mono.just(Map.of(
            "error", "Order service is temporarily unavailable",
            "retryAfter", "30"
        ));
    }

    @GetMapping("/inventory")
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Mono<Map<String, String>> inventoryFallback() {
        return Mono.just(Map.of("error", "Inventory service is temporarily unavailable"));
    }
}
