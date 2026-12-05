package com.cloudOps.deploymentService.config;

import graphql.scalars.ExtendedScalars;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.graphql.execution.RuntimeWiringConfigurer;

@Configuration(proxyBeanMethods = false)
public class GraphQLScalarConfig {

    @Bean
    RuntimeWiringConfigurer longScalarConfigurer() {
        return wiring -> wiring.scalar(ExtendedScalars.GraphQLLong);
    }
}
