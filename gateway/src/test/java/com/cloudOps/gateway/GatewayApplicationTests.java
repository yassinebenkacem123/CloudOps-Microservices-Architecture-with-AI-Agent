package com.cloudOps.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionLocator;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest
@ActiveProfiles("test")
class GatewayApplicationTests {

	@Autowired
	private RouteDefinitionLocator routes;

	@Autowired
	private Environment environment;

	@Test
	void loadsOnlyTheExplicitBusinessRoutes() {
		assertThat(environment.getProperty("spring.cloud.gateway.discovery.locator.enabled", Boolean.class))
				.isFalse();
		assertThat(routes.getRouteDefinitions().collectList().block(Duration.ofSeconds(5)))
				.extracting(RouteDefinition::getId,
						route -> route.getUri().toString(),
						route -> route.getPredicates().get(0).getName(),
						route -> List.copyOf(route.getPredicates().get(0).getArgs().values()),
						route -> route.getFilters().get(0).getName(),
						route -> route.getFilters().get(0).getArgs().get("_genkey_0"))
				.containsExactlyInAnyOrder(
						tuple("project-service-route", "lb://PROJECTSERVICE", "Path",
								List.of("/projectservice/api/v1/project/**", "/projectservice/api/v1/projects/**"),
								"StripPrefix", "1"),
						tuple("deployment-service-route", "lb://DEPLOYMENTSERVICE", "Path",
								List.of("/deploymentservice/graphql"), "StripPrefix", "1"));
	}

}
