package com.logitrack.delivery.service;

import java.time.Clock;

import com.logitrack.delivery.dto.CourierResponse;
import com.logitrack.delivery.entity.Courier;
import com.logitrack.delivery.exception.ResourceNotFoundException;
import com.logitrack.delivery.repository.CourierRepository;
import com.logitrack.delivery.security.AuthenticatedUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CourierService {

    private static final Logger log = LoggerFactory.getLogger(CourierService.class);

    private final CourierRepository courierRepository;
    private final DeliveryService deliveryService;
    private final Clock clock;

    public CourierService(CourierRepository courierRepository, DeliveryService deliveryService, Clock clock) {
        this.courierRepository = courierRepository;
        this.deliveryService = deliveryService;
        this.clock = clock;
    }

    /**
     * Puts the calling courier online or offline. The courier is registered the first time this is called, and
     * going online immediately picks up deliveries that were waiting for a courier.
     */
    @Transactional
    public CourierResponse setAvailability(AuthenticatedUser caller, boolean available) {
        Courier courier = courierRepository.findByIdForUpdate(caller.id())
                .orElseGet(() -> new Courier(caller.id(), displayName(caller), clock.instant()));
        if (available) {
            courier.goOnline();
        } else {
            courier.goOffline();
        }
        courierRepository.save(courier);
        log.info("Courier {} is now {}", courier.getId(), courier.getStatus());

        if (available) {
            deliveryService.assignPending();
        }
        return CourierResponse.from(courier);
    }

    @Transactional(readOnly = true)
    public CourierResponse getCurrent(AuthenticatedUser caller) {
        return courierRepository.findById(caller.id())
                .map(CourierResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Courier not registered yet: set your availability first"));
    }

    @Transactional(readOnly = true)
    public Page<CourierResponse> list(Pageable pageable) {
        return courierRepository.findAll(pageable).map(CourierResponse::from);
    }

    private static String displayName(AuthenticatedUser caller) {
        if (caller.name() != null && !caller.name().isBlank()) {
            return caller.name();
        }
        if (caller.email() != null && !caller.email().isBlank()) {
            return caller.email();
        }
        return caller.id().toString();
    }
}
