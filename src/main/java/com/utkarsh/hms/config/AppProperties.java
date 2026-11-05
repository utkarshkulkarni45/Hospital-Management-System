package com.utkarsh.hms.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

@ConfigurationProperties(prefix = "app")
public record AppProperties(String zoneId, Booking booking, Jwt jwt) {

    public AppProperties {
        if (zoneId == null || zoneId.isBlank()) {
            zoneId = "Asia/Kolkata";
        }
        if (booking == null) {
            booking = new Booking(new BigDecimal("500"));
        }
        if (jwt == null) {
            jwt = new Jwt(null, 15, 7);
        }
    }

    public record Booking(BigDecimal defaultConsultationFee) {
    }

    public record Jwt(String secret, long accessTokenMinutes, long refreshTokenDays) {
    }
}
