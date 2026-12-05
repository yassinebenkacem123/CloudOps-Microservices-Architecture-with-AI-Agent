package com.cloudOps.deploymentService.dto;

import java.util.List;

/** Page of deployments with a zero-based page number. */
public record DeploymentPageResponse(
        List<DeploymentResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious
) {

    public DeploymentPageResponse {
        content = List.copyOf(content);
    }
}
