package com.logitrack.delivery.repository;

import java.util.Optional;
import java.util.UUID;

import com.logitrack.delivery.entity.Courier;
import com.logitrack.delivery.entity.CourierStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CourierRepository extends JpaRepository<Courier, UUID> {

    /**
     * Picks the available courier with the fewest open deliveries (the one that has waited longest wins ties)
     * and locks the row so concurrent assignments cannot overbook it.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Courier> findFirstByStatusAndActiveDeliveriesLessThanOrderByActiveDeliveriesAscLastAssignedAtAsc(
            CourierStatus status, int maxActiveDeliveries);

    default Optional<Courier> findNextAssignable(int maxActiveDeliveries) {
        return findFirstByStatusAndActiveDeliveriesLessThanOrderByActiveDeliveriesAscLastAssignedAtAsc(
                CourierStatus.AVAILABLE, maxActiveDeliveries);
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Courier c where c.id = :id")
    Optional<Courier> findByIdForUpdate(@Param("id") UUID id);
}
