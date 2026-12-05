package com.cloudOps.deploymentService.exception;

/** Carries a public GraphQL message and a stable application error code. */
public final class DeploymentApiException extends RuntimeException {

    private final String code;

    private DeploymentApiException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }

    public static DeploymentApiException badRequest(String message) {
        return new DeploymentApiException("BAD_REQUEST", message);
    }

    public static DeploymentApiException notFound(String message) {
        return new DeploymentApiException("NOT_FOUND", message);
    }

    public static DeploymentApiException conflict(String message) {
        return new DeploymentApiException("CONFLICT", message);
    }

    public static DeploymentApiException transition(String message) {
        return new DeploymentApiException("INVALID_STATUS_TRANSITION", message);
    }

    public static DeploymentApiException downstream(String message) {
        return new DeploymentApiException("DOWNSTREAM_SERVICE_UNAVAILABLE", message);
    }
}
