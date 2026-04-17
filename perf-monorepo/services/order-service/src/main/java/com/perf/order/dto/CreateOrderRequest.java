package com.perf.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;
import java.math.BigDecimal;
import java.util.List;

@Data
public class CreateOrderRequest {
    @NotBlank(message = "customerId is required")
    private String customerId;

    @NotEmpty(message = "Order must have at least one item")
    @Valid
    private List<OrderItemRequest> items;

    @Data
    public static class OrderItemRequest {
        @NotBlank private String productId;
        @Min(1) @Max(100) private Integer quantity;
        @NotNull @DecimalMin("0.01") private BigDecimal unitPrice;
    }
}
