package com.cloudOps.deploymentService.graphql;

import com.cloudOps.deploymentService.config.GraphQLContextInterceptor;
import com.cloudOps.deploymentService.config.GraphQLScalarConfig;
import com.cloudOps.deploymentService.controller.DeploymentController;
import com.cloudOps.deploymentService.controller.DeploymentLogController;
import com.cloudOps.deploymentService.controller.DeploymentStepController;
import com.cloudOps.deploymentService.dto.DeploymentLogPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentLogResponse;
import com.cloudOps.deploymentService.dto.DeploymentPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentResponse;
import com.cloudOps.deploymentService.dto.DeploymentStepResponse;
import com.cloudOps.deploymentService.dto.TriggerDeploymentInput;
import com.cloudOps.deploymentService.enums.DeploymentStatus;
import com.cloudOps.deploymentService.enums.DeploymentStepStatus;
import com.cloudOps.deploymentService.enums.LogLevel;
import com.cloudOps.deploymentService.exception.DeploymentApiException;
import com.cloudOps.deploymentService.exception.GraphQLExceptionHandler;
import com.cloudOps.deploymentService.services.IDeploymentLogService;
import com.cloudOps.deploymentService.services.IDeploymentService;
import com.cloudOps.deploymentService.services.IDeploymentStepService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.graphql.autoconfigure.GraphQlAutoConfiguration;
import org.springframework.boot.graphql.autoconfigure.servlet.GraphQlWebMvcAutoConfiguration;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.graphql.server.WebGraphQlHandler;
import org.springframework.graphql.test.tester.WebGraphQlTester;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({DeploymentController.class, DeploymentStepController.class, DeploymentLogController.class})
@ImportAutoConfiguration({GraphQlAutoConfiguration.class, GraphQlWebMvcAutoConfiguration.class,
        ValidationAutoConfiguration.class})
@ContextConfiguration(classes = {DeploymentController.class, DeploymentStepController.class,
        DeploymentLogController.class, GraphQLScalarConfig.class, GraphQLContextInterceptor.class,
        GraphQLExceptionHandler.class})
@ActiveProfiles("test")
class DeploymentGraphQlControllerTest {

    private static final UUID ORGANIZATION = UUID.fromString("814a5bd9-eff9-4e3a-bb70-15f82d031a01");
    private static final UUID OTHER_ORGANIZATION = UUID.fromString("814a5bd9-eff9-4e3a-bb70-15f82d031a02");
    private static final UUID PROJECT = UUID.fromString("814a5bd9-eff9-4e3a-bb70-15f82d031a03");
    private static final UUID ENVIRONMENT = UUID.fromString("814a5bd9-eff9-4e3a-bb70-15f82d031a04");
    private static final UUID DEPLOYMENT = UUID.fromString("814a5bd9-eff9-4e3a-bb70-15f82d031a05");
    private static final UUID RETRY = UUID.fromString("814a5bd9-eff9-4e3a-bb70-15f82d031a06");
    private static final String CREATED_AT = "2026-12-05T12:00:00Z";

    @Autowired
    private WebGraphQlHandler handler;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IDeploymentService deployments;

    @MockitoBean
    private IDeploymentStepService steps;

    @MockitoBean
    private IDeploymentLogService logs;

    private WebGraphQlTester graphQl;

    @BeforeEach
    void setUp() {
        graphQl = tester(ORGANIZATION);
    }

    @Test
    void resolvesDeploymentAndDoesNotCallUnrequestedNestedServices() {
        when(deployments.getDeploymentById(DEPLOYMENT, ORGANIZATION)).thenReturn(deployment(DEPLOYMENT, DeploymentStatus.PENDING));

        graphQl.document("query($id: ID!) { deployment(id: $id) { deploymentId status } }")
                .variable("id", DEPLOYMENT.toString()).execute()
                .path("deployment.deploymentId").entity(String.class).isEqualTo(DEPLOYMENT.toString())
                .path("deployment.status").entity(String.class).isEqualTo("PENDING");

        verifyNoInteractions(steps, logs);
    }

    @Test
    void resolvesHistoryWithSchemaDefaultsAndPassesExplicitNullsThrough() {
        DeploymentPageResponse page = new DeploymentPageResponse(List.of(), 0, 20, 0, 0, false, false);
        when(deployments.getDeploymentsByProject(PROJECT, ORGANIZATION, 0, 20)).thenReturn(page);
        when(deployments.getDeploymentsByProject(PROJECT, ORGANIZATION, null, null)).thenReturn(page);

        graphQl.document("""
                query($project: ID!) {
                  omitted: deployments(projectId: $project) { page size content { deploymentId } }
                  explicit: deployments(projectId: $project, page: null, size: null) { page size }
                }
                """).variable("project", PROJECT.toString()).execute()
                .path("omitted.size").entity(Integer.class).isEqualTo(20)
                .path("omitted.content").entityList(Object.class).hasSize(0)
                .path("explicit.size").entity(Integer.class).isEqualTo(20);

        verify(deployments).getDeploymentsByProject(PROJECT, ORGANIZATION, 0, 20);
        verify(deployments).getDeploymentsByProject(PROJECT, ORGANIZATION, null, null);
        verifyNoInteractions(steps, logs);
    }

    @Test
    void resolvesTriggerCancelAndRetry() {
        TriggerDeploymentInput input = new TriggerDeploymentInput(PROJECT, ENVIRONMENT, "main");
        when(deployments.triggerDeployment(input, ORGANIZATION)).thenReturn(deployment(DEPLOYMENT, DeploymentStatus.PENDING));
        when(deployments.cancelDeployment(DEPLOYMENT, ORGANIZATION)).thenReturn(deployment(DEPLOYMENT, DeploymentStatus.CANCELLED));
        when(deployments.retryDeployment(DEPLOYMENT, ORGANIZATION)).thenReturn(deployment(RETRY, DeploymentStatus.PENDING));

        graphQl.document("""
                mutation($project: ID!, $environment: ID!) {
                  triggerDeployment(input: {projectId: $project, environmentId: $environment, branch: "main"}) {
                    deploymentId status
                  }
                }
                """).variable("project", PROJECT.toString()).variable("environment", ENVIRONMENT.toString()).execute()
                .path("triggerDeployment.deploymentId").entity(String.class).isEqualTo(DEPLOYMENT.toString());
        graphQl.document("mutation($id: ID!) { cancelDeployment(id: $id) { status } }")
                .variable("id", DEPLOYMENT.toString()).execute()
                .path("cancelDeployment.status").entity(String.class).isEqualTo("CANCELLED");
        graphQl.document("mutation($id: ID!) { retryDeployment(id: $id) { deploymentId } }")
                .variable("id", DEPLOYMENT.toString()).execute()
                .path("retryDeployment.deploymentId").entity(String.class).isEqualTo(RETRY.toString());
    }

    @Test
    void resolvesStepsAndLogsOnlyWhenRequested() {
        when(deployments.getDeploymentById(DEPLOYMENT, ORGANIZATION)).thenReturn(deployment(DEPLOYMENT, DeploymentStatus.PENDING));
        DeploymentStepResponse step = new DeploymentStepResponse(DEPLOYMENT, "Clone repository", 1,
                DeploymentStepStatus.PENDING, null, null);
        when(steps.getStepsByDeploymentId(DEPLOYMENT, ORGANIZATION)).thenReturn(List.of(step));
        DeploymentLogResponse entry = new DeploymentLogResponse(DEPLOYMENT, LogLevel.INFO, "Deployment requested.", CREATED_AT);
        DeploymentLogPageResponse page = new DeploymentLogPageResponse(List.of(entry), 0, 50, 1, 1, false, false);
        when(logs.getLogsByDeploymentId(DEPLOYMENT, ORGANIZATION, 0, 50)).thenReturn(page);
        when(logs.getLogsByDeploymentId(DEPLOYMENT, ORGANIZATION, null, null)).thenReturn(page);

        graphQl.document("""
                query($id: ID!) {
                  deployment(id: $id) {
                    steps { name }
                    logs { size content { message } }
                    explicit: logs(page: null, size: null) { size }
                  }
                }
                """).variable("id", DEPLOYMENT.toString()).execute()
                .path("deployment.steps[0].name").entity(String.class).isEqualTo("Clone repository")
                .path("deployment.logs.size").entity(Integer.class).isEqualTo(50)
                .path("deployment.logs.content[0].message").entity(String.class).isEqualTo("Deployment requested.")
                .path("deployment.explicit.size").entity(Integer.class).isEqualTo(50);

        verify(logs).getLogsByDeploymentId(DEPLOYMENT, ORGANIZATION, 0, 50);
        verify(logs).getLogsByDeploymentId(DEPLOYMENT, ORGANIZATION, null, null);
    }

    @Test
    void rejectsBlankBranchBeforeCallingTheService() {
        var response = graphQl.document("""
                mutation($project: ID!, $environment: ID!) {
                  triggerDeployment(input: {projectId: $project, environmentId: $environment, branch: " "}) { status }
                }
                """).variable("project", PROJECT.toString()).variable("environment", ENVIRONMENT.toString())
                .execute().returnResponse();

        assertThat(response.getErrors()).singleElement().satisfies(error ->
                assertThat(error.getExtensions()).containsEntry("code", "BAD_REQUEST"));
        verifyNoInteractions(deployments);
    }

    @Test
    void rejectsMalformedDeploymentIdBeforeCallingTheService() {
        var response = graphQl.document("{ deployment(id: \"invalid\") { deploymentId } }").execute().returnResponse();

        assertThat(response.getErrors()).singleElement().satisfies(error ->
                assertThat(error.getExtensions()).containsEntry("code", "BAD_REQUEST"));
        verifyNoInteractions(deployments);
    }

    @Test
    void forwardsOrganizationContextForTenantScopedLookup() {
        when(deployments.getDeploymentById(DEPLOYMENT, OTHER_ORGANIZATION))
                .thenThrow(DeploymentApiException.notFound("Deployment not found."));

        var response = tester(OTHER_ORGANIZATION).document("query($id: ID!) { deployment(id: $id) { status } }")
                .variable("id", DEPLOYMENT.toString()).execute().returnResponse();

        assertThat(response.getErrors()).singleElement().satisfies(error ->
                assertThat(error.getExtensions()).containsEntry("code", "NOT_FOUND"));
        verify(deployments).getDeploymentById(DEPLOYMENT, OTHER_ORGANIZATION);
        verifyNoInteractions(steps, logs);
    }

    @ParameterizedTest
    @MethodSource("executionErrors")
    void returnsHttp200WithStructuredExecutionErrors(RuntimeException failure, String code) throws Exception {
        when(deployments.getDeploymentById(DEPLOYMENT, ORGANIZATION)).thenThrow(failure);

        sendQuery(ORGANIZATION.toString(), MediaType.APPLICATION_JSON)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors[0].extensions.code").value(code))
                .andExpect(jsonPath("$.errors[0].path[0]").value("deployment"))
                .andExpect(jsonPath("$.errors[0].extensions.stackTrace").doesNotExist())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).doesNotContain("private-detail"));
    }

    static Stream<Arguments> executionErrors() {
        return Stream.of(
                Arguments.of(
                        DeploymentApiException.transition("Invalid status transition."), "INVALID_STATUS_TRANSITION"),
                Arguments.of(
                        DeploymentApiException.downstream("Project Service is unavailable."), "DOWNSTREAM_SERVICE_UNAVAILABLE"),
                Arguments.of(
                        new OptimisticLockingFailureException("private-detail"), "CONFLICT"),
                Arguments.of(
                        new IllegalStateException("private-detail"), "INTERNAL_ERROR"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"not-a-uuid", "1-1-1-1-1"})
    void returnsHttp400ForInvalidOrganizationHeaderWithGraphQlResponseMediaType(String organization) throws Exception {
        sendQuery(organization, MediaType.parseMediaType("application/graphql-response+json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].extensions.code").value("BAD_REQUEST"));

        verifyNoInteractions(deployments, steps, logs);
    }

    @Test
    void returnsHttp200ForInvalidOrganizationHeaderWithLegacyJsonMediaType() throws Exception {
        sendQuery(null, MediaType.APPLICATION_JSON)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors[0].extensions.code").value("BAD_REQUEST"));
        verifyNoInteractions(deployments, steps, logs);
    }

    @Test
    void classifiesSchemaValidationErrorsWithoutRunningResolvers() {
        var response = graphQl.document("{ deployment { status } }").execute().returnResponse();

        assertThat(response.getErrors()).singleElement().satisfies(error ->
                assertThat(error.getExtensions()).containsEntry("code", "BAD_REQUEST"));
        verifyNoInteractions(deployments);
    }

    private WebGraphQlTester tester(UUID organization) {
        return WebGraphQlTester.builder(handler).header("X-Organization-Id", organization.toString()).build();
    }

    private ResultActions sendQuery(String organization, MediaType accept) throws Exception {
        MockHttpServletRequestBuilder request = post("/graphql").contentType(MediaType.APPLICATION_JSON).accept(accept)
                .content("""
                        {"query":"query($id: ID!) { deployment(id: $id) { status } }","variables":{"id":"%s"}}
                        """.formatted(DEPLOYMENT));
        if (organization != null) {
            request.header("X-Organization-Id", organization);
        }
        ResultActions result = mockMvc.perform(request);
        if (result.andReturn().getRequest().isAsyncStarted()) {
            return mockMvc.perform(asyncDispatch(result.andReturn()));
        }
        return result;
    }

    private static DeploymentResponse deployment(UUID id, DeploymentStatus status) {
        return new DeploymentResponse(id, ORGANIZATION, PROJECT, ENVIRONMENT, "main", null,
                "local-developer", status, CREATED_AT, null, null);
    }
}
