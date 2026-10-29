package com.logitrack.order.repository;

import java.util.UUID;

import com.logitrack.order.entity.Order;
import com.logitrack.order.entity.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    Page<Order> findByStatus(OrderStatus status, Pageable pageable);

    Page<Order> findByCustomerId(UUID customerId, Pageable pageable);

    Page<Order> findByCustomerIdAndStatus(UUID customerId, OrderStatus status, Pageable pageable);

    Page<Order> findByCourierId(UUID courierId, Pageable pageable);

    Page<Order> findByCourierIdAndStatus(UUID courierId, OrderStatus status, Pageable pageable);
}
