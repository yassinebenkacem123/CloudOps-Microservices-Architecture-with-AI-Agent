package com.cloudOps.deploymentService.exception;

import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import graphql.schema.DataFetchingEnvironment;
import jakarta.persistence.OptimisticLockException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.graphql.execution.DataFetcherExceptionResolverAdapter;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.stereotype.Component;
import org.springframework.validation.BindException;
import org.springframework.validation.method.MethodValidationException;

import java.util.Map;

@Component
public class GraphQLExceptionHandler extends DataFetcherExceptionResolverAdapter {

    @Override
    protected GraphQLError resolveToSingleError(Throwable exception, DataFetchingEnvironment environment) {
        if (exception instanceof DeploymentApiException apiException) {
            ErrorType type = switch (apiException.code()) {
                case "NOT_FOUND" -> ErrorType.NOT_FOUND;
                case "DOWNSTREAM_SERVICE_UNAVAILABLE" -> ErrorType.INTERNAL_ERROR;
                default -> ErrorType.BAD_REQUEST;
            };
            return error(environment, type, apiException.code(), apiException.getMessage());
        }
        if (exception instanceof BindException || exception instanceof ConstraintViolationException
                || exception instanceof MethodValidationException) {
            return error(environment, ErrorType.BAD_REQUEST, "BAD_REQUEST", "Invalid GraphQL arguments.");
        }
        if (exception instanceof OptimisticLockingFailureException || exception instanceof OptimisticLockException) {
            return error(environment, ErrorType.BAD_REQUEST, "CONFLICT", "The deployment changed concurrently.");
        }
        logger.error("Unhandled GraphQL failure for execution " + environment.getExecutionId()
                + " (" + exception.getClass().getSimpleName() + ")");
        return error(environment, ErrorType.INTERNAL_ERROR, "INTERNAL_ERROR", "The request could not be completed.");
    }

    private GraphQLError error(DataFetchingEnvironment environment, ErrorType type, String code, String message) {
        return GraphqlErrorBuilder.newError(environment)
                .message("%s", message)
                .errorType(type)
                .extensions(Map.of("code", code))
                .build();
    }
}
