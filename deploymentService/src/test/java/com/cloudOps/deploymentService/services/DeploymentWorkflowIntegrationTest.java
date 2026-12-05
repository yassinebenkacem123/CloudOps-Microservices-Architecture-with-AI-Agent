package com.cloudOps.deploymentService.services;

import com.cloudOps.deploymentService.client.ProjectDeploymentValidator;
import com.cloudOps.deploymentService.dto.DeploymentLogResponse;
import com.cloudOps.deploymentService.dto.DeploymentResponse;
import com.cloudOps.deploymentService.dto.DeploymentStepResponse;
import com.cloudOps.deploymentService.dto.TriggerDeploymentInput;
import com.cloudOps.deploymentService.enums.DeploymentStatus;
import com.cloudOps.deploymentService.enums.DeploymentStepStatus;
import com.cloudOps.deploymentService.enums.LogLevel;
import com.cloudOps.deploymentService.exception.DeploymentApiException;
import com.cloudOps.deploymentService.repository.DeploymentLogRepo;
import com.cloudOps.deploymentService.repository.DeploymentRepo;
import com.cloudOps.deploymentService.repository.DeploymentStepRepo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class DeploymentWorkflowIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired private IDeploymentService service;
    @Autowired private IDeploymentStepService steps;
    @Autowired private IDeploymentLogService logs;
    @Autowired private DeploymentRepo deploymentRepo;
    @Autowired private DeploymentStepRepo stepRepo;
    @Autowired private DeploymentLogRepo logRepo;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private ProjectDeploymentValidator remote;

    private final UUID organization = UUID.randomUUID();
    private final UUID otherOrganization = UUID.randomUUID();
    private final TriggerDeploymentInput input = new TriggerDeploymentInput(UUID.randomUUID(), UUID.randomUUID(), "main");

    @Test
    void commitsCreationAndCancellationWithStepsAndLogsAndScopesChildReads() {
        assertRemoteValidationRunsOutsideDatabaseTransaction();

        DeploymentResponse created = service.triggerDeployment(input, organization);
        UUID id = created.deploymentId();

        assertThat(service.getDeploymentById(id, organization)).isEqualTo(created);
        assertThat(steps.getStepsByDeploymentId(id, organization)).extracting(DeploymentStepResponse::stepOrder)
                .containsExactly(1, 2, 3, 4, 5);
        assertThat(logs.getLogsByDeploymentId(id, organization, null, null).content())
                .extracting(DeploymentLogResponse::message).containsExactly("Deployment requested.");
        assertMissing(() -> service.getDeploymentById(id, otherOrganization));
        assertMissing(() -> steps.getStepsByDeploymentId(id, otherOrganization));
        assertMissing(() -> logs.getLogsByDeploymentId(id, otherOrganization, null, null));

        DeploymentResponse cancellation = service.cancelDeployment(id, organization);
        assertThat(service.cancelDeployment(id, organization)).isEqualTo(cancellation);
        assertThat(cancellation.status()).isEqualTo(DeploymentStatus.CANCELLED);
        assertThat(steps.getStepsByDeploymentId(id, organization)).allSatisfy(step -> {
            assertThat(step.status()).isEqualTo(DeploymentStepStatus.CANCELLED);
            assertThat(step.finishedAt()).isEqualTo(cancellation.finishedAt());
        });
        assertThat(logs.getLogsByDeploymentId(id, organization, null, null).content())
                .extracting(DeploymentLogResponse::message).containsExactly("Deployment requested.", "Deployment cancelled.");
    }

    @Test
    void scopedHistoryAndLogsPageStablyWhenTimestampsTie() {
        UUID first = service.triggerDeployment(input, organization).deploymentId();
        UUID second = service.triggerDeployment(input, organization).deploymentId();
        service.triggerDeployment(input, otherOrganization);
        jdbc.update("update deployments set created_at = current_timestamp where organization_id = ?", organization);

        var expectedDeployments = List.of(first, second).stream()
                .sorted(Comparator.comparing(UUID::toString).reversed()).toList();
        var history = service.getDeploymentsByProject(input.projectId(), organization, 0, 1);
        assertThat(history.totalElements()).isEqualTo(2);
        assertThat(history.hasNext()).isTrue();
        assertThat(history.content().get(0).deploymentId()).isEqualTo(expectedDeployments.get(0));
        assertThat(service.getDeploymentsByProject(input.projectId(), organization, 1, 1).content().get(0).deploymentId())
                .isEqualTo(expectedDeployments.get(1));

        var initial = logs.getLogsByDeploymentId(first, organization, 0, 1).content().get(0);
        var next = logs.appendLog(first, LogLevel.INFO, "Worker recorded a lifecycle event.");
        jdbc.update("update deployment_logs set timestamp = current_timestamp where deployment_id = ?", first);
        var expectedLogs = List.of(initial.deploymentLogId(), next.deploymentLogId()).stream()
                .sorted(Comparator.comparing(UUID::toString)).toList();
        var logPage = logs.getLogsByDeploymentId(first, organization, 0, 1);
        assertThat(logPage.totalElements()).isEqualTo(2);
        assertThat(logPage.content().get(0).deploymentLogId()).isEqualTo(expectedLogs.get(0));
        assertThat(logs.getLogsByDeploymentId(first, organization, 1, 1).content().get(0).deploymentLogId())
                .isEqualTo(expectedLogs.get(1));
    }

    @Test
    void retriesAFailedAttemptAndKeepsItsRevisionStepsAndHistory() {
        assertRemoteValidationRunsOutsideDatabaseTransaction();
        UUID original = service.triggerDeployment(input, organization).deploymentId();
        String sha = "b".repeat(40);
        service.transitionStatus(original, organization, DeploymentStatus.QUEUED, null);
        service.transitionStatus(original, organization, DeploymentStatus.BUILDING, sha);
        UUID cloneStep = steps.getStepsByDeploymentId(original, organization).get(0).deploymentStepId();
        steps.startStep(original, cloneStep);
        steps.failStep(original, cloneStep);
        DeploymentResponse failed = service.transitionStatus(original, organization, DeploymentStatus.FAILED, null);

        DeploymentResponse retry = service.retryDeployment(original, organization);

        assertThat(retry.deploymentId()).isNotEqualTo(original);
        assertThat(retry.status()).isEqualTo(DeploymentStatus.PENDING);
        assertThat(retry.commitSha()).isEqualTo(sha);
        assertThat(retry.startedAt()).isNull();
        assertThat(service.getDeploymentById(original, organization)).isEqualTo(failed);
        assertThat(steps.getStepsByDeploymentId(original, organization).get(0).status()).isEqualTo(DeploymentStepStatus.FAILED);
        assertThat(steps.getStepsByDeploymentId(retry.deploymentId(), organization))
                .allMatch(step -> step.status() == DeploymentStepStatus.PENDING);
        assertThat(logs.getLogsByDeploymentId(retry.deploymentId(), organization, null, null).content())
                .extracting(DeploymentLogResponse::message).containsExactly("Deployment retried from " + original + ".");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "deployment_steps|name <> 'Clone repository'",
            "deployment_logs|message <> 'Deployment requested.'"
    })
    void rollsBackWholeCreationWhenAChildInsertIsRejected(String table, String predicate) {
        // The test-only constraint rejects new inserts without altering existing fixture rows.
        jdbc.execute("alter table " + table + " add constraint reject_fixture_insert check (" + predicate + ") not valid");
        long parents = deploymentRepo.count();
        long stepCount = stepRepo.count();
        long logCount = logRepo.count();
        try {
            assertThatExceptionOfType(DataIntegrityViolationException.class)
                    .isThrownBy(() -> service.triggerDeployment(input, organization));
            assertThat(deploymentRepo.count()).isEqualTo(parents);
            assertThat(stepRepo.count()).isEqualTo(stepCount);
            assertThat(logRepo.count()).isEqualTo(logCount);
        } finally {
            jdbc.execute("alter table " + table + " drop constraint reject_fixture_insert");
        }
    }

    private void assertRemoteValidationRunsOutsideDatabaseTransaction() {
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return null;
        }).when(remote).validate(input.projectId(), input.environmentId(), organization);
    }

    @Test
    void rollsBackCancellationIfTheAuditLogCannotBeSaved() {
        UUID id = service.triggerDeployment(input, organization).deploymentId();
        jdbc.execute("""
                alter table deployment_logs add constraint reject_cancellation_log
                check (message <> 'Deployment cancelled.') not valid
                """);
        try {
            assertThatExceptionOfType(DataIntegrityViolationException.class)
                    .isThrownBy(() -> service.cancelDeployment(id, organization));
            assertThat(service.getDeploymentById(id, organization).status()).isEqualTo(DeploymentStatus.PENDING);
            assertThat(steps.getStepsByDeploymentId(id, organization))
                    .allMatch(step -> step.status() == DeploymentStepStatus.PENDING && step.finishedAt() == null);
            assertThat(logs.getLogsByDeploymentId(id, organization, null, null).totalElements()).isEqualTo(1);
        } finally {
            jdbc.execute("alter table deployment_logs drop constraint reject_cancellation_log");
        }
    }

    private static void assertMissing(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatExceptionOfType(DeploymentApiException.class).isThrownBy(call)
                .satisfies(error -> assertThat(error.code()).isEqualTo("NOT_FOUND"));
    }
}
