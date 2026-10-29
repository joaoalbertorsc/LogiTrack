package com.logitrack.delivery.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.logitrack.delivery.dto.CourierResponse;
import com.logitrack.delivery.entity.Courier;
import com.logitrack.delivery.entity.CourierStatus;
import com.logitrack.delivery.exception.ResourceNotFoundException;
import com.logitrack.delivery.repository.CourierRepository;
import com.logitrack.delivery.security.AuthenticatedUser;
import com.logitrack.delivery.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class CourierServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private CourierRepository courierRepository;

    @Mock
    private DeliveryService deliveryService;

    private CourierService courierService;

    @BeforeEach
    void setUp() {
        courierService = new CourierService(courierRepository, deliveryService, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static AuthenticatedUser courierUser(UUID id, String name) {
        return new AuthenticatedUser(id, name, "rui@logitrack.com", Set.of(Role.ENTREGADOR));
    }

    @Test
    void goingOnlineForTheFirstTimeRegistersTheCourierAndPicksUpWaitingDeliveries() {
        UUID id = UUID.randomUUID();
        when(courierRepository.findByIdForUpdate(id)).thenReturn(Optional.empty());

        CourierResponse response = courierService.setAvailability(courierUser(id, "Rui Lima"), true);

        ArgumentCaptor<Courier> captor = ArgumentCaptor.forClass(Courier.class);
        verify(courierRepository).save(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo(id);
        assertThat(captor.getValue().getName()).isEqualTo("Rui Lima");
        assertThat(response.status()).isEqualTo(CourierStatus.AVAILABLE);
        verify(deliveryService).assignPending();
    }

    @Test
    void goingOfflineDoesNotAssignAnything() {
        UUID id = UUID.randomUUID();
        Courier courier = new Courier(id, "Rui Lima", NOW);
        courier.goOnline();
        when(courierRepository.findByIdForUpdate(id)).thenReturn(Optional.of(courier));

        CourierResponse response = courierService.setAvailability(courierUser(id, "Rui Lima"), false);

        assertThat(response.status()).isEqualTo(CourierStatus.UNAVAILABLE);
        verify(deliveryService, never()).assignPending();
    }

    @Test
    void theNameFallsBackToTheEmailWhenTheTokenHasNoName() {
        UUID id = UUID.randomUUID();
        when(courierRepository.findByIdForUpdate(id)).thenReturn(Optional.empty());

        CourierResponse response = courierService.setAvailability(courierUser(id, null), true);

        assertThat(response.name()).isEqualTo("rui@logitrack.com");
    }

    @Test
    void getCurrentReturnsTheRegisteredCourier() {
        UUID id = UUID.randomUUID();
        when(courierRepository.findById(id)).thenReturn(Optional.of(new Courier(id, "Rui Lima", NOW)));

        assertThat(courierService.getCurrent(courierUser(id, "Rui Lima")).id()).isEqualTo(id);
    }

    @Test
    void getCurrentFailsForCouriersThatNeverWentOnline() {
        UUID id = UUID.randomUUID();
        when(courierRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> courierService.getCurrent(courierUser(id, "Rui Lima")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void listMapsEveryCourier() {
        Courier courier = new Courier(UUID.randomUUID(), "Rui Lima", NOW);
        PageRequest page = PageRequest.of(0, 10);
        when(courierRepository.findAll(page)).thenReturn(new PageImpl<>(List.of(courier)));

        assertThat(courierService.list(page).getContent()).extracting(CourierResponse::name)
                .containsExactly("Rui Lima");
    }
}
