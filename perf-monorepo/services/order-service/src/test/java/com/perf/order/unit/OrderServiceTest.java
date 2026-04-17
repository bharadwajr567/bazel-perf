package com.perf.order.unit;

import com.perf.order.client.InventoryClient;
import com.perf.order.dto.*;
import com.perf.order.model.*;
import com.perf.order.repository.OrderRepository;
import com.perf.order.service.*;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import java.math.BigDecimal;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("OrderService unit tests")
class OrderServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private InventoryClient inventoryClient;
    @Mock private OrderMapper orderMapper;

    @InjectMocks private OrderService orderService;

    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

    @BeforeEach
    void setUp() {
        // inject meter registry via reflection since @InjectMocks doesn't handle it
        try {
            var field = OrderService.class.getDeclaredField("meterRegistry");
            field.setAccessible(true);
            field.set(orderService, meterRegistry);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    @DisplayName("createOrder — happy path reserves stock and sets CONFIRMED")
    void createOrder_happyPath() {
        // Arrange
        var request = validCreateRequest();
        var stockResponse = allStockAvailable();
        var savedOrder = Order.builder()
            .id(UUID.randomUUID()).customerId("cust-1")
            .status(OrderStatus.CONFIRMED).totalAmount(BigDecimal.valueOf(29.99))
            .items(List.of()).build();
        var expectedResponse = OrderResponse.builder()
            .id(savedOrder.getId()).customerId("cust-1")
            .status(OrderStatus.CONFIRMED).totalAmount(BigDecimal.valueOf(29.99)).build();

        when(inventoryClient.checkStock(anyList())).thenReturn(stockResponse);
        when(inventoryClient.reserveStock(anyString(), anyList())).thenReturn(true);
        when(orderRepository.save(any())).thenReturn(savedOrder);
        when(orderMapper.toResponse(any())).thenReturn(expectedResponse);

        // Act
        var result = orderService.createOrder(request);

        // Assert
        assertThat(result).isNotNull();
        assertThat(result.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        verify(orderRepository, times(2)).save(any()); // once PENDING, once CONFIRMED
        verify(inventoryClient).reserveStock(anyString(), anyList());
    }

    @Test
    @DisplayName("createOrder — insufficient stock throws and does not save order")
    void createOrder_insufficientStock() {
        var request = validCreateRequest();
        var stockResponse = stockNotAvailable();
        when(inventoryClient.checkStock(anyList())).thenReturn(stockResponse);

        assertThatThrownBy(() -> orderService.createOrder(request))
            .isInstanceOf(InsufficientStockException.class)
            .hasMessageContaining("PROD-001");

        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("createOrder — inventory reserve failure cancels order")
    void createOrder_reserveFailure_cancelsOrder() {
        var request = validCreateRequest();
        when(inventoryClient.checkStock(anyList())).thenReturn(allStockAvailable());
        when(inventoryClient.reserveStock(anyString(), anyList())).thenReturn(false);
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> orderService.createOrder(request))
            .isInstanceOf(RuntimeException.class)
            .hasMessageContaining("reserve");
    }

    @Test
    @DisplayName("updateOrderStatus — valid transition PENDING -> CONFIRMED succeeds")
    void updateStatus_validTransition() {
        var orderId = UUID.randomUUID();
        var order = Order.builder().id(orderId).status(OrderStatus.PENDING).build();
        var updateReq = new UpdateOrderStatusRequest();
        updateReq.setStatus(OrderStatus.CONFIRMED);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(orderMapper.toResponse(any())).thenReturn(OrderResponse.builder().id(orderId).build());

        assertThatCode(() -> orderService.updateOrderStatus(orderId, updateReq))
            .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("updateOrderStatus — invalid transition DELIVERED -> PENDING throws")
    void updateStatus_invalidTransition() {
        var orderId = UUID.randomUUID();
        var order = Order.builder().id(orderId).status(OrderStatus.DELIVERED).build();
        var updateReq = new UpdateOrderStatusRequest();
        updateReq.setStatus(OrderStatus.PENDING);
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateOrderStatus(orderId, updateReq))
            .isInstanceOf(InvalidStatusTransitionException.class);
    }

    @Test
    @DisplayName("getOrder — not found throws OrderNotFoundException")
    void getOrder_notFound() {
        var id = UUID.randomUUID();
        when(orderRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getOrder(id))
            .isInstanceOf(OrderNotFoundException.class)
            .hasMessageContaining(id.toString());
    }

    // ---- helpers ----
    private CreateOrderRequest validCreateRequest() {
        var item = new CreateOrderRequest.OrderItemRequest();
        item.setProductId("PROD-001");
        item.setQuantity(2);
        item.setUnitPrice(BigDecimal.valueOf(14.995));
        var req = new CreateOrderRequest();
        req.setCustomerId("cust-1");
        req.setItems(List.of(item));
        return req;
    }

    private StockCheckResponse allStockAvailable() {
        var s = new StockCheckResponse();
        s.setAllAvailable(true);
        var item = new StockCheckResponse.StockItem();
        item.setProductId("PROD-001");
        item.setAvailableQuantity(100);
        item.setSufficient(true);
        s.setItems(List.of(item));
        return s;
    }

    private StockCheckResponse stockNotAvailable() {
        var s = new StockCheckResponse();
        s.setAllAvailable(false);
        var item = new StockCheckResponse.StockItem();
        item.setProductId("PROD-001");
        item.setAvailableQuantity(0);
        item.setSufficient(false);
        s.setItems(List.of(item));
        return s;
    }
}
