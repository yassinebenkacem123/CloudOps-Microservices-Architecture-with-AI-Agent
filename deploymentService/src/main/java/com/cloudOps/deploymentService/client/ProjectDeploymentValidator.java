package com.cloudOps.deploymentService.client;

import com.cloudOps.deploymentService.client.dto.EnvironmentResponse;
import com.cloudOps.deploymentService.client.dto.ProjectResponse;
import com.cloudOps.deploymentService.client.dto.SourceRepositoryResponse;
import com.cloudOps.deploymentService.exception.DeploymentApiException;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;
import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class ProjectDeploymentValidator {

    private final ProjectServiceClient projectService;
    private final JsonMapper jsonMapper;

    public void validate(UUID projectId, UUID environmentId, UUID organizationId) {
        ProjectResponse project = get(() -> projectService.getProjectById(projectId, organizationId),
                "Project not found", null);
        if (!projectId.equals(project.projectId()) || project.organizationId() == null || project.status() == null) {
            throw invalidResponse();
        }
        if (!organizationId.equals(project.organizationId())) {
            throw DeploymentApiException.notFound("Project not found");
        }
        if (!"ACTIVE".equals(project.status())) {
            throw DeploymentApiException.conflict("Project must be active to deploy");
        }

        // Project Service verifies membership through the project-scoped path.
        EnvironmentResponse environment = get(() -> projectService.getEnvironment(projectId, environmentId),
                "Environment not found", "Environment not found with id " + environmentId + " for project " + projectId);
        if (!environmentId.equals(environment.environmentId())) {
            throw invalidResponse();
        }

        SourceRepositoryResponse repository = get(() -> projectService.getRepository(projectId),
                "Source repository not configured", "Source repository not found for project " + projectId);
        if (repository.sourceRepositoryId() == null) {
            throw invalidResponse();
        }
        if (!"GITHUB".equals(repository.gitProvider())
                || repository.repositoryUrl() == null || repository.repositoryUrl().isBlank()) {
            throw DeploymentApiException.conflict("A configured GitHub repository is required to deploy");
        }
    }

    private <T> T get(Supplier<T> request, String notFoundMessage, String legacyNotFoundMessage) {
        try {
            T response = request.get();
            if (response == null) {
                throw invalidResponse();
            }
            return response;
        } catch (FeignException error) {
            if (error.status() == 404 || isLegacyNotFound(error, legacyNotFoundMessage)) {
                throw DeploymentApiException.notFound(notFoundMessage);
            }
            throw DeploymentApiException.downstream("Project Service request failed");
        }
    }

    private boolean isLegacyNotFound(FeignException error, String expectedMessage) {
        // The existing environment and repository handlers wrap their missing-resource exceptions as HTTP 500.
        if (error.status() != 500 || expectedMessage == null) {
            return false;
        }
        try {
            JsonNode body = jsonMapper.readTree(error.contentUTF8());
            return body != null && expectedMessage.equals(body.path("errorMessage").asString());
        } catch (JacksonException ignored) {
            return false;
        }
    }

    private static DeploymentApiException invalidResponse() {
        return DeploymentApiException.downstream("Project Service returned an invalid response");
    }
}
