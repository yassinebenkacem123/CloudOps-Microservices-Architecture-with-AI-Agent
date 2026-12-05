package com.cloudOps.deploymentService;

import com.cloudOps.deploymentService.client.ProjectServiceClient;
import com.cloudOps.deploymentService.services.DeploymentIdentityProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;

import java.time.Clock;
import java.time.Duration;

@SpringBootApplication
@EnableFeignClients(clients = ProjectServiceClient.class)
public class DeploymentServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(DeploymentServiceApplication.class, args);
	}

	@Bean
	Clock deploymentClock() {
		// PostgreSQL stores timestamps with microsecond precision.
		return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
	}

	@Bean
	DeploymentIdentityProvider deploymentIdentityProvider() {
		return () -> "dev-user";
	}
}
