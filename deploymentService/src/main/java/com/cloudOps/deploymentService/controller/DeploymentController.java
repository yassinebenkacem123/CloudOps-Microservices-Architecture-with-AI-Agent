package com.cloudOps.deploymentService.controller;

import com.cloudOps.deploymentService.dto.DeploymentPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentResponse;
import com.cloudOps.deploymentService.dto.TriggerDeploymentInput;
import com.cloudOps.deploymentService.services.IDeploymentService;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Profile;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.ContextValue;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;

import java.util.UUID;

@Controller
@Profile({"local", "test"})
public class DeploymentController {

    private final IDeploymentService deploymentService;

    public DeploymentController(IDeploymentService deploymentService) {
        this.deploymentService = deploymentService;
    }

    @QueryMapping
    public DeploymentResponse deployment(@Argument UUID id, @ContextValue UUID organizationId) {
        return deploymentService.getDeploymentById(id, organizationId);
    }

    @QueryMapping
    public DeploymentPageResponse deployments(
            @Argument UUID projectId, @Argument @Nullable Integer page, @Argument @Nullable Integer size,
            @ContextValue UUID organizationId) {
        return deploymentService.getDeploymentsByProject(projectId, organizationId, page, size);
    }

    @MutationMapping
    public DeploymentResponse triggerDeployment(@Argument @Valid TriggerDeploymentInput input,
                                                @ContextValue UUID organizationId) {
        return deploymentService.triggerDeployment(input, organizationId);
    }

    @MutationMapping
    public DeploymentResponse cancelDeployment(@Argument UUID id, @ContextValue UUID organizationId) {
        return deploymentService.cancelDeployment(id, organizationId);
    }

    @MutationMapping
    public DeploymentResponse retryDeployment(@Argument UUID id, @ContextValue UUID organizationId) {
        return deploymentService.retryDeployment(id, organizationId);
    }
}
