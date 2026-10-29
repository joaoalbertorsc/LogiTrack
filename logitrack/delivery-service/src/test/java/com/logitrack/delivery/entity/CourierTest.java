package com.logitrack.delivery.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class CourierTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void newCouriersStartOfflineWithoutDeliveries() {
        Courier courier = new Courier(UUID.randomUUID(), "Rui", NOW);

        assertThat(courier.getStatus()).isEqualTo(CourierStatus.UNAVAILABLE);
        assertThat(courier.getActiveDeliveries()).isZero();
        assertThat(courier.getLastAssignedAt()).isEqualTo(NOW);
    }

    @Test
    void goingOnlineAndOfflineTogglesTheStatus() {
        Courier courier = new Courier(UUID.randomUUID(), "Rui", NOW);

        courier.goOnline();
        assertThat(courier.getStatus()).isEqualTo(CourierStatus.AVAILABLE);

        courier.goOffline();
        assertThat(courier.getStatus()).isEqualTo(CourierStatus.UNAVAILABLE);
    }

    @Test
    void assignmentsAndReleasesKeepTheCounterInSync() {
        Courier courier = new Courier(UUID.randomUUID(), "Rui", NOW);
        Instant later = NOW.plusSeconds(60);

        courier.registerAssignment(later);
        courier.registerAssignment(later);
        courier.releaseDelivery();

        assertThat(courier.getActiveDeliveries()).isEqualTo(1);
        assertThat(courier.getLastAssignedAt()).isEqualTo(later);
    }

    @Test
    void theCounterNeverGoesBelowZero() {
        Courier courier = new Courier(UUID.randomUUID(), "Rui", NOW);

        courier.releaseDelivery();

        assertThat(courier.getActiveDeliveries()).isZero();
    }
}
