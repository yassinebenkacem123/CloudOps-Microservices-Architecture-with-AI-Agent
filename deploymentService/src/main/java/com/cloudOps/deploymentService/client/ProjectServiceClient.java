package com.cloudOps.deploymentService.client;

import com.cloudOps.deploymentService.client.dto.EnvironmentResponse;
import com.cloudOps.deploymentService.client.dto.ProjectResponse;
import com.cloudOps.deploymentService.client.dto.SourceRepositoryResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

import java.util.UUID;

@FeignClient(name = "PROJECTSERVICE")
public interface ProjectServiceClient {

    @GetMapping("/api/v1/project/{id}")
    ProjectResponse getProjectById(@PathVariable("id") UUID projectId,
                                   @RequestHeader("X-Organization-Id") UUID organizationId);

    @GetMapping("/api/v1/projects/{projectId}/environments/{environmentId}")
    EnvironmentResponse getEnvironment(@PathVariable("projectId") UUID projectId,
                                       @PathVariable("environmentId") UUID environmentId);

    @GetMapping("/api/v1/projects/{projectId}/repository")
    SourceRepositoryResponse getRepository(@PathVariable("projectId") UUID projectId);
}
