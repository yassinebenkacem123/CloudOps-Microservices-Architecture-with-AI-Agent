package com.cloudOps.deploymentService.dto;

import java.util.List;

/** Page of deployment log entries with a zero-based page number. */
public record DeploymentLogPageResponse(
        List<DeploymentLogResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious
) {

    public DeploymentLogPageResponse {
        content = List.copyOf(content);
    }
}
