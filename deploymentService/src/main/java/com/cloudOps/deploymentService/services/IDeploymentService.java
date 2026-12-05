package com.cloudOps.deploymentService.services;

import com.cloudOps.deploymentService.dto.DeploymentPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentResponse;
import com.cloudOps.deploymentService.dto.TriggerDeploymentInput;
import com.cloudOps.deploymentService.enums.DeploymentStatus;

import java.util.UUID;

public interface IDeploymentService {

    DeploymentResponse triggerDeployment(TriggerDeploymentInput input, UUID organizationId);

    DeploymentResponse getDeploymentById(UUID deploymentId, UUID organizationId);

    DeploymentPageResponse getDeploymentsByProject(UUID projectId, UUID organizationId, Integer page, Integer size);

    DeploymentResponse cancelDeployment(UUID deploymentId, UUID organizationId);

    DeploymentResponse retryDeployment(UUID deploymentId, UUID organizationId);

    /** A worker can provide a resolved revision when entering BUILDING. */
    DeploymentResponse transitionStatus(UUID deploymentId, UUID organizationId, DeploymentStatus target, String commitSha);
}
