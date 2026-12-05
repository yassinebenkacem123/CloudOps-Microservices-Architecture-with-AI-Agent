package com.cloudOps.deploymentService.services;

import com.cloudOps.deploymentService.dto.DeploymentStepResponse;
import com.cloudOps.deploymentService.models.Deployment;

import java.util.List;
import java.util.UUID;

public interface IDeploymentStepService {

    void initializeSteps(Deployment deployment);

    List<DeploymentStepResponse> getStepsByDeploymentId(UUID deploymentId, UUID organizationId);

    void cancelPendingSteps(Deployment deployment);

    DeploymentStepResponse startStep(UUID deploymentId, UUID stepId);

    DeploymentStepResponse completeStep(UUID deploymentId, UUID stepId);

    DeploymentStepResponse failStep(UUID deploymentId, UUID stepId);

    DeploymentStepResponse skipStep(UUID deploymentId, UUID stepId);
}
