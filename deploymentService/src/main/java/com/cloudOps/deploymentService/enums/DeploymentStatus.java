package com.cloudOps.deploymentService.enums;

public enum DeploymentStatus {
    PENDING,
    QUEUED,
    BUILDING,
    DEPLOYING,
    SUCCESS,
    FAILED,
    CANCELLED
}
