package com.cloudOps.deploymentService.dto;

import com.cloudOps.deploymentService.enums.LogLevel;

import java.util.UUID;

/** Read-only deployment log entry with an ISO-8601 timestamp. */
public record DeploymentLogResponse(
        UUID deploymentLogId,
        LogLevel level,
        String message,
        String timestamp
) {
}
