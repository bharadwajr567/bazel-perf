package com.perf.order.dto;

import lombok.Data;
import java.util.List;

@Data
public class StockCheckResponse {
    private List<StockItem> items;
    private boolean allAvailable;

    @Data
    public static class StockItem {
        private String productId;
        private Integer availableQuantity;
        private boolean sufficient;
    }
}
