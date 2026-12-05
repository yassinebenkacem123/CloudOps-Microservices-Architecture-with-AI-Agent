package com.cloudOps.deploymentService.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record EnvironmentResponse(UUID environmentId) {
}
