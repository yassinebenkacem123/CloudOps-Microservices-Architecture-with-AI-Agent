package com.cloudOps.deploymentService.services;

import com.cloudOps.deploymentService.dto.DeploymentLogPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentLogResponse;
import com.cloudOps.deploymentService.enums.LogLevel;
import com.cloudOps.deploymentService.models.Deployment;

import java.util.UUID;

public interface IDeploymentLogService {

    /** Associates a trusted, application-authored message with an unsaved deployment. */
    void appendInitialLog(Deployment deployment, LogLevel level, String message);

    /**
     * Appends a trusted, application-authored message. Callers must exclude credentials,
     * access tokens, repository URLs and raw worker or downstream output.
     */
    DeploymentLogResponse appendLog(UUID deploymentId, LogLevel level, String message);

    DeploymentLogPageResponse getLogsByDeploymentId(UUID deploymentId, UUID organizationId, Integer page, Integer size);
}
