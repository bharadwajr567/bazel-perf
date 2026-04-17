package com.perf.order.repository;

import com.perf.order.model.Order;
import com.perf.order.model.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.Instant;
import java.util.UUID;

@Repository
public interface OrderRepository extends JpaRepository<Order, UUID> {

    Page<Order> findByCustomerId(String customerId, Pageable pageable);

    Page<Order> findByStatus(OrderStatus status, Pageable pageable);

    @Query("SELECT o FROM Order o WHERE o.customerId = :customerId AND o.status = :status")
    Page<Order> findByCustomerIdAndStatus(
        @Param("customerId") String customerId,
        @Param("status") OrderStatus status,
        Pageable pageable
    );

    @Query("SELECT COUNT(o) FROM Order o WHERE o.createdAt > :since")
    long countOrdersSince(@Param("since") Instant since);

    @Query("SELECT SUM(o.totalAmount) FROM Order o WHERE o.status = :status AND o.createdAt > :since")
    java.math.BigDecimal sumRevenueByStatusSince(
        @Param("status") OrderStatus status,
        @Param("since") Instant since
    );
}
