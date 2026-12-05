package com.cloudOps.deploymentService.mapper;

import com.cloudOps.deploymentService.dto.DeploymentStepResponse;
import com.cloudOps.deploymentService.models.DeploymentStep;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
public class DeploymentStepMapper {

    public DeploymentStepResponse toResponse(DeploymentStep step) {
        return new DeploymentStepResponse(step.getDeploymentStepId(), step.getName(), step.getStepOrder(),
                step.getStatus(), Objects.toString(step.getStartedAt(), null),
                Objects.toString(step.getFinishedAt(), null));
    }
}
