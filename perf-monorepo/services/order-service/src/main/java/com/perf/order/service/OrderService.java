package com.perf.order.service;

import com.perf.order.client.InventoryClient;
import com.perf.order.dto.*;
import com.perf.order.model.*;
import com.perf.order.repository.OrderRepository;
import io.micrometer.core.annotation.Timed;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {

    private final OrderRepository orderRepository;
    private final InventoryClient inventoryClient;
    private final MeterRegistry meterRegistry;
    private final OrderMapper orderMapper;

    @Transactional
    @Timed(value = "order.service.create", description = "Time to create an order")
    public OrderResponse createOrder(CreateOrderRequest request) {
        log.info("Creating order for customer {}", request.getCustomerId());

        // 1. Check inventory
        var productIds = request.getItems().stream()
            .map(CreateOrderRequest.OrderItemRequest::getProductId)
            .collect(Collectors.toList());

        var stockResponse = inventoryClient.checkStock(productIds);
        if (!stockResponse.isAllAvailable()) {
            var insufficient = stockResponse.getItems().stream()
                .filter(i -> !i.isSufficient())
                .map(StockCheckResponse.StockItem::getProductId)
                .collect(Collectors.joining(", "));
            throw new InsufficientStockException("Insufficient stock for: " + insufficient);
        }

        // 2. Build order
        var items = request.getItems().stream()
            .map(i -> OrderItem.builder()
                .productId(i.getProductId())
                .quantity(i.getQuantity())
                .unitPrice(i.getUnitPrice())
                .build())
            .collect(Collectors.toList());

        var total = items.stream()
            .map(OrderItem::lineTotal)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        var order = Order.builder()
            .customerId(request.getCustomerId())
            .items(items)
            .totalAmount(total)
            .status(OrderStatus.PENDING)
            .build();

        order = orderRepository.save(order);

        // 3. Reserve inventory (async-safe: saga pattern - compensate on failure)
        var stockItems = request.getItems().stream()
            .map(i -> StockCheckRequest.StockItem.builder()
                .productId(i.getProductId())
                .quantity(i.getQuantity())
                .build())
            .collect(Collectors.toList());

        boolean reserved = inventoryClient.reserveStock(order.getId().toString(), stockItems);
        if (!reserved) {
            order.setStatus(OrderStatus.CANCELLED);
            orderRepository.save(order);
            meterRegistry.counter("order.cancelled.stock_reserve_failed").increment();
            throw new RuntimeException("Failed to reserve inventory — order cancelled");
        }

        order.setStatus(OrderStatus.CONFIRMED);
        order = orderRepository.save(order);

        meterRegistry.counter("order.created").increment();
        meterRegistry.gauge("order.total_amount", order.getTotalAmount().doubleValue());

        log.info("Order {} created successfully for customer {}", order.getId(), order.getCustomerId());
        return orderMapper.toResponse(order);
    }

    @Timed(value = "order.service.get")
    public OrderResponse getOrder(UUID orderId) {
        return orderRepository.findById(orderId)
            .map(orderMapper::toResponse)
            .orElseThrow(() -> new OrderNotFoundException("Order not found: " + orderId));
    }

    @Timed(value = "order.service.list")
    public Page<OrderResponse> listOrders(String customerId, int page, int size) {
        var pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        return orderRepository.findByCustomerId(customerId, pageable)
            .map(orderMapper::toResponse);
    }

    @Transactional
    @Timed(value = "order.service.update_status")
    public OrderResponse updateOrderStatus(UUID orderId, UpdateOrderStatusRequest request) {
        var order = orderRepository.findById(orderId)
            .orElseThrow(() -> new OrderNotFoundException("Order not found: " + orderId));

        validateStatusTransition(order.getStatus(), request.getStatus());
        order.setStatus(request.getStatus());
        order = orderRepository.save(order);

        meterRegistry.counter("order.status.updated",
            "from", order.getStatus().name(),
            "to", request.getStatus().name()).increment();

        return orderMapper.toResponse(order);
    }

    private void validateStatusTransition(OrderStatus current, OrderStatus next) {
        var allowed = Map.of(
            OrderStatus.PENDING, Set.of(OrderStatus.CONFIRMED, OrderStatus.CANCELLED),
            OrderStatus.CONFIRMED, Set.of(OrderStatus.SHIPPED, OrderStatus.CANCELLED),
            OrderStatus.SHIPPED, Set.of(OrderStatus.DELIVERED)
        );
        if (!allowed.getOrDefault(current, Set.of()).contains(next)) {
            throw new InvalidStatusTransitionException(
                String.format("Cannot transition from %s to %s", current, next));
        }
    }
}
