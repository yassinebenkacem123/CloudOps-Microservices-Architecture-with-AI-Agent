package com.cloudOps.deploymentService.dto;

import com.cloudOps.deploymentService.enums.DeploymentStepStatus;

import java.util.UUID;

/** Deployment step with ISO-8601 timestamps. */
public record DeploymentStepResponse(
        UUID deploymentStepId,
        String name,
        Integer stepOrder,
        DeploymentStepStatus status,
        String startedAt,
        String finishedAt
) {
}
