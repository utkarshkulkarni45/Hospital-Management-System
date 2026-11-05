package com.utkarsh.hms.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * "Now" always comes from an injected clock bound to the hospital's zone, so
 * slot maths stays correct when the server runs in UTC and tests can freeze time.
 */
@Configuration
public class TimeConfig {

    @Bean
    Clock clock(AppProperties properties) {
        return Clock.system(ZoneId.of(properties.zoneId()));
    }

    @Bean
    ZoneId hospitalZone(AppProperties properties) {
        return ZoneId.of(properties.zoneId());
    }
}
