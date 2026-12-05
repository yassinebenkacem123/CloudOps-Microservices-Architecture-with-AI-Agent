package com.cloudOps.deploymentService.client;

import com.cloudOps.deploymentService.client.dto.EnvironmentResponse;
import com.cloudOps.deploymentService.client.dto.ProjectResponse;
import com.cloudOps.deploymentService.client.dto.SourceRepositoryResponse;
import com.cloudOps.deploymentService.exception.DeploymentApiException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ProjectDeploymentValidatorTest {

    private final UUID projectId = UUID.randomUUID();
    private final UUID environmentId = UUID.randomUUID();
    private final UUID organizationId = UUID.randomUUID();

    private final ProjectServiceClient client = mock(ProjectServiceClient.class);
    private final ProjectDeploymentValidator validator = new ProjectDeploymentValidator(client, new JsonMapper());

    @Test
    void rejectsForeignProjectsBeforeRequestingTheirChildren() {
        when(client.getProjectById(projectId, organizationId))
                .thenReturn(new ProjectResponse(projectId, UUID.randomUUID(), "ACTIVE"));

        assertValidationError("NOT_FOUND");
        verify(client).getProjectById(projectId, organizationId);
        verifyNoMoreInteractions(client);
    }

    @Test
    void rejectsArchivedProjectsBeforeRequestingTheirChildren() {
        when(client.getProjectById(projectId, organizationId))
                .thenReturn(new ProjectResponse(projectId, organizationId, "ARCHIVED"));

        assertValidationError("CONFLICT");
        verify(client).getProjectById(projectId, organizationId);
        verifyNoMoreInteractions(client);
    }

    @Test
    void rejectsResponsesWithEnvironmentIdMismatch() {
        stubActiveProject();
        when(client.getEnvironment(projectId, environmentId)).thenReturn(new EnvironmentResponse(UUID.randomUUID()));

        assertValidationError("DOWNSTREAM_SERVICE_UNAVAILABLE");
        verify(client).getProjectById(projectId, organizationId);
        verify(client).getEnvironment(projectId, environmentId);
        verifyNoMoreInteractions(client);
    }

    @Test
    void rejectsAnUnsupportedRepositoryProvider() {
        stubActiveProject();
        when(client.getEnvironment(projectId, environmentId)).thenReturn(new EnvironmentResponse(environmentId));
        when(client.getRepository(projectId))
                .thenReturn(new SourceRepositoryResponse(UUID.randomUUID(), "https://gitlab.com/example/fixture", "GITLAB"));

        assertValidationError("CONFLICT");
    }

    private void stubActiveProject() {
        when(client.getProjectById(projectId, organizationId))
                .thenReturn(new ProjectResponse(projectId, organizationId, "ACTIVE"));
    }

    private void assertValidationError(String code) {
        assertThatThrownBy(() -> validator.validate(projectId, environmentId, organizationId))
                .isInstanceOfSatisfying(DeploymentApiException.class, error -> assertThat(error.code()).isEqualTo(code));
    }
}
