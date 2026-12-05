package com.cloudOps.deploymentService.mapper;

import com.cloudOps.deploymentService.dto.DeploymentPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentResponse;
import com.cloudOps.deploymentService.models.Deployment;
import org.springframework.data.domain.Page;

import java.time.Instant;

public final class DeploymentMapper {

    private DeploymentMapper() {
    }

    public static DeploymentResponse toResponse(Deployment deployment) {
        return new DeploymentResponse(
                deployment.getDeploymentId(), deployment.getOrganizationId(), deployment.getProjectId(),
                deployment.getEnvironmentId(), deployment.getBranch(), deployment.getCommitSha(),
                deployment.getCreatedBy(), deployment.getStatus(), timestamp(deployment.getCreatedAt()),
                timestamp(deployment.getStartedAt()), timestamp(deployment.getFinishedAt()));
    }

    public static DeploymentPageResponse toPage(Page<Deployment> page) {
        return new DeploymentPageResponse(
                page.map(DeploymentMapper::toResponse).getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.hasNext(), page.hasPrevious());
    }

    private static String timestamp(Instant value) {
        return value == null ? null : value.toString();
    }
}
