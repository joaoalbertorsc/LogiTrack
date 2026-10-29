package com.logitrack.delivery.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "logitrack.delivery")
public record DeliveryProperties(int maxActiveDeliveries) {
}
