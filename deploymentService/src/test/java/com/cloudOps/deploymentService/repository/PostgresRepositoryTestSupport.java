package com.cloudOps.deploymentService.repository;

import com.cloudOps.deploymentService.DeploymentServiceApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(classes = {DeploymentServiceApplication.class, PostgresRepositoryTestSupport.PostgresConfig.class})
@ActiveProfiles("test")
abstract class PostgresRepositoryTestSupport {

    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresConfig {

        @Bean(initMethod = "start", destroyMethod = "stop")
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:16-alpine");
        }

        @Bean
        DynamicPropertyRegistrar postgresProperties(PostgreSQLContainer postgres) {
            return registry -> {
                registry.add("spring.datasource.url", postgres::getJdbcUrl);
                registry.add("spring.datasource.username", postgres::getUsername);
                registry.add("spring.datasource.password", postgres::getPassword);
            };
        }
    }
}
