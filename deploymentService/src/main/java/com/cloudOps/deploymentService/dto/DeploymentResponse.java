package com.cloudOps.deploymentService.dto;

import com.cloudOps.deploymentService.enums.DeploymentStatus;

import java.util.UUID;

/** Deployment summary with ISO-8601 timestamps. */
public record DeploymentResponse(
        UUID deploymentId,
        UUID organizationId,
        UUID projectId,
        UUID environmentId,
        String branch,
        String commitSha,
        String createdBy,
        DeploymentStatus status,
        String createdAt,
        String startedAt,
        String finishedAt
) {
}
