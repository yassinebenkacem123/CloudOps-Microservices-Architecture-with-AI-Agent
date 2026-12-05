package com.cloudOps.deploymentService.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record TriggerDeploymentInput(
        @NotNull UUID projectId,
        @NotNull UUID environmentId,
        @NotBlank @Size(max = 255) String branch
) {
}
