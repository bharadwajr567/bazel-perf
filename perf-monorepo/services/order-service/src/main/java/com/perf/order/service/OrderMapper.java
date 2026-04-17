package com.perf.order.service;

import com.perf.order.dto.OrderResponse;
import com.perf.order.model.Order;
import com.perf.order.model.OrderItem;
import org.mapstruct.*;
import java.util.List;

@Mapper(componentModel = "spring")
public interface OrderMapper {

    @Mapping(target = "items", source = "items")
    OrderResponse toResponse(Order order);

    @Mapping(target = "lineTotal", expression = "java(item.lineTotal())")
    OrderResponse.OrderItemResponse toItemResponse(OrderItem item);

    List<OrderResponse.OrderItemResponse> toItemResponseList(List<OrderItem> items);
}
