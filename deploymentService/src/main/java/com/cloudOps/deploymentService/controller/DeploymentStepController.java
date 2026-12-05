package com.cloudOps.deploymentService.controller;

import com.cloudOps.deploymentService.dto.DeploymentResponse;
import com.cloudOps.deploymentService.dto.DeploymentStepResponse;
import com.cloudOps.deploymentService.services.IDeploymentStepService;
import org.springframework.context.annotation.Profile;
import org.springframework.graphql.data.method.annotation.ContextValue;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

import java.util.List;
import java.util.UUID;

@Controller
@Profile({"local", "test"})
public class DeploymentStepController {

    private final IDeploymentStepService stepService;

    public DeploymentStepController(IDeploymentStepService stepService) {
        this.stepService = stepService;
    }

    @SchemaMapping(typeName = "Deployment", field = "steps")
    public List<DeploymentStepResponse> steps(DeploymentResponse deployment, @ContextValue UUID organizationId) {
        return stepService.getStepsByDeploymentId(deployment.deploymentId(), organizationId);
    }
}
