package com.perf.order.dto;

import lombok.Builder;
import lombok.Data;
import java.util.List;

@Data @Builder
public class StockCheckRequest {
    private List<String> productIds;

    @Data @Builder
    public static class StockItem {
        private String productId;
        private Integer quantity;
    }
}
