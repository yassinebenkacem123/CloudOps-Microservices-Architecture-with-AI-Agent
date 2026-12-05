package com.cloudOps.deploymentService.controller;

import com.cloudOps.deploymentService.dto.DeploymentLogPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentResponse;
import com.cloudOps.deploymentService.services.IDeploymentLogService;
import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Profile;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.ContextValue;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

import java.util.UUID;

@Controller
@Profile({"local", "test"})
public class DeploymentLogController {

    private final IDeploymentLogService logService;

    public DeploymentLogController(IDeploymentLogService logService) {
        this.logService = logService;
    }

    @SchemaMapping(typeName = "Deployment", field = "logs")
    public DeploymentLogPageResponse logs(
            DeploymentResponse deployment, @Argument @Nullable Integer page, @Argument @Nullable Integer size,
            @ContextValue UUID organizationId) {
        return logService.getLogsByDeploymentId(deployment.deploymentId(), organizationId, page, size);
    }
}
