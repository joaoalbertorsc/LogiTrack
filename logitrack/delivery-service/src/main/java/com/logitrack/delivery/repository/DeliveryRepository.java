package com.logitrack.delivery.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.logitrack.delivery.entity.Delivery;
import com.logitrack.delivery.entity.DeliveryStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryRepository extends JpaRepository<Delivery, UUID> {

    Optional<Delivery> findByOrderId(UUID orderId);

    boolean existsByOrderId(UUID orderId);

    List<Delivery> findByStatusOrderByCreatedAtAsc(DeliveryStatus status);

    Page<Delivery> findByStatus(DeliveryStatus status, Pageable pageable);

    Page<Delivery> findByCourierId(UUID courierId, Pageable pageable);

    Page<Delivery> findByCourierIdAndStatus(UUID courierId, DeliveryStatus status, Pageable pageable);
}
