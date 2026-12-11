package com.cloudOps.deploymentService.graphql;

import com.cloudOps.deploymentService.config.GraphQLContextInterceptor;
import com.cloudOps.deploymentService.controller.DeploymentController;
import com.cloudOps.deploymentService.controller.DeploymentLogController;
import com.cloudOps.deploymentService.controller.DeploymentStepController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.graphql.server.WebGraphQlHandler;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression test for the deployment service GraphQL wiring.
 *
 * <p>Resolvers used to be annotated with {@code @Profile({"local", "test"})}. The Compose
 * {@code default} profile therefore started with an unmapped GraphQL schema, and every mutation
 * failed with {@code NullValueInNonNullableField} because no data fetcher was registered. This test
 * boots the application with no active profile and asserts that the resolvers and the organization
 * interceptor are registered.
 */
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "eureka.client.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Testcontainers
class DefaultProfileGraphQlWiringIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private ApplicationContext context;

    @Test
    void registersGraphQlResolversAndInterceptorWithoutAnActiveProfile() {
        assertThat(context.getEnvironment().getActiveProfiles()).isEmpty();

        assertThat(context.getBeansOfType(DeploymentController.class)).hasSize(1);
        assertThat(context.getBeansOfType(DeploymentStepController.class)).hasSize(1);
        assertThat(context.getBeansOfType(DeploymentLogController.class)).hasSize(1);
        assertThat(context.getBeansOfType(GraphQLContextInterceptor.class)).hasSize(1);
        assertThat(context.getBean(WebGraphQlHandler.class)).isNotNull();
    }
}
