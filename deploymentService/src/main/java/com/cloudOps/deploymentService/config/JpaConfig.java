package com.cloudOps.deploymentService.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

import java.time.Clock;
import java.util.Optional;

@Configuration
@EnableJpaAuditing(dateTimeProviderRef = "deploymentAuditTime")
public class JpaConfig {

    @Bean
    DateTimeProvider deploymentAuditTime(Clock deploymentClock) {
        return () -> Optional.of(deploymentClock.instant());
    }
}
