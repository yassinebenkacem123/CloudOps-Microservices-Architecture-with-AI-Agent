package com.cloudOps.deploymentService.config;

import graphql.ExecutionResultImpl;
import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import org.springframework.context.annotation.Profile;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.graphql.server.WebGraphQlInterceptor;
import org.springframework.graphql.server.WebGraphQlRequest;
import org.springframework.graphql.server.WebGraphQlResponse;
import org.springframework.graphql.support.DefaultExecutionGraphQlResponse;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@Profile({"local", "test"})
public class GraphQLContextInterceptor implements WebGraphQlInterceptor {

    private static final String ORGANIZATION_HEADER = "X-Organization-Id";

    @Override
    public Mono<WebGraphQlResponse> intercept(WebGraphQlRequest request, Chain chain) {
        List<String> headers = request.getHeaders().getOrEmpty(ORGANIZATION_HEADER);
        if (headers.isEmpty() || headers.size() == 1 && headers.get(0).isBlank()) {
            return reject(request, "X-Organization-Id is required.");
        }
        if (headers.size() != 1) {
            return reject(request, "X-Organization-Id must contain one UUID.");
        }

        String header = headers.get(0);
        UUID organizationId;
        try {
            organizationId = UUID.fromString(header);
        } catch (IllegalArgumentException ex) {
            return reject(request, "X-Organization-Id must be a valid UUID.");
        }
        if (!organizationId.toString().equalsIgnoreCase(header)) {
            return reject(request, "X-Organization-Id must be a valid UUID.");
        }

        request.configureExecutionInput((input, builder) -> builder
                .graphQLContext(Map.of("organizationId", organizationId))
                .build());
        return chain.next(request).map(GraphQLContextInterceptor::classifyRequestErrors);
    }

    private static Mono<WebGraphQlResponse> reject(WebGraphQlRequest request, String message) {
        GraphQLError error = GraphqlErrorBuilder.newError()
                .message(message)
                .errorType(ErrorType.BAD_REQUEST)
                .extensions(Map.of("code", "BAD_REQUEST"))
                .build();
        return Mono.just(new WebGraphQlResponse(
                new DefaultExecutionGraphQlResponse(request.toExecutionInput(), new ExecutionResultImpl(error))));
    }

    private static WebGraphQlResponse classifyRequestErrors(WebGraphQlResponse response) {
        if (response.getExecutionResult().isDataPresent()) {
            return response;
        }
        List<GraphQLError> errors = response.getExecutionResult().getErrors().stream()
                .map(GraphQLContextInterceptor::classifyRequestError)
                .toList();
        return response.transform(builder -> builder.errors(errors).build());
    }

    private static GraphQLError classifyRequestError(GraphQLError error) {
        if (error.getErrorType() == graphql.ErrorType.InvalidSyntax
                || error.getErrorType() == graphql.ErrorType.ValidationError) {
            return GraphqlErrorBuilder.newError()
                    .message("Invalid GraphQL document or variables.")
                    .locations(error.getLocations())
                    .errorType(ErrorType.BAD_REQUEST)
                    .extensions(Map.of("code", "BAD_REQUEST"))
                    .build();
        }
        return error;
    }
}
