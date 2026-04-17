package com.perf.order.config;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.jvm.*;
import io.micrometer.core.instrument.binder.system.ProcessorMetrics;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.*;
import org.springframework.web.client.RestTemplate;
import java.time.Duration;

@Configuration
public class AppConfig {

    @Bean
    public RestTemplate restTemplate(RestTemplateBuilder builder) {
        return builder
            .connectTimeout(Duration.ofMillis(500))
            .readTimeout(Duration.ofSeconds(5))
            .build();
    }

    @Bean
    public JvmMemoryMetrics jvmMemoryMetrics(MeterRegistry registry) {
        var metrics = new JvmMemoryMetrics();
        metrics.bindTo(registry);
        return metrics;
    }

    @Bean
    public JvmGcMetrics jvmGcMetrics(MeterRegistry registry) {
        var metrics = new JvmGcMetrics();
        metrics.bindTo(registry);
        return metrics;
    }

    @Bean
    public ProcessorMetrics processorMetrics(MeterRegistry registry) {
        var metrics = new ProcessorMetrics();
        metrics.bindTo(registry);
        return metrics;
    }

    @Bean
    public JvmThreadMetrics jvmThreadMetrics(MeterRegistry registry) {
        var metrics = new JvmThreadMetrics();
        metrics.bindTo(registry);
        return metrics;
    }
}
