package com.cloudOps.deploymentService.services.impl;

import com.cloudOps.deploymentService.client.ProjectDeploymentValidator;
import com.cloudOps.deploymentService.dto.TriggerDeploymentInput;
import com.cloudOps.deploymentService.enums.DeploymentStatus;
import com.cloudOps.deploymentService.enums.DeploymentStepStatus;
import com.cloudOps.deploymentService.enums.LogLevel;
import com.cloudOps.deploymentService.exception.DeploymentApiException;
import com.cloudOps.deploymentService.models.Deployment;
import com.cloudOps.deploymentService.models.DeploymentStep;
import com.cloudOps.deploymentService.repository.DeploymentRepo;
import com.cloudOps.deploymentService.repository.DeploymentStepRepo;
import com.cloudOps.deploymentService.services.IDeploymentLogService;
import com.cloudOps.deploymentService.services.IDeploymentStepService;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeploymentServiceImplTest {

    private static final UUID ORGANIZATION = UUID.randomUUID();
    private static final UUID PROJECT = UUID.randomUUID();
    private static final UUID ENVIRONMENT = UUID.randomUUID();
    private static final UUID ID = UUID.randomUUID();
    private static final UUID NEW_ID = UUID.randomUUID();
    private static final String SHA = "a".repeat(40);
    private static final Instant NOW = Instant.parse("2026-12-06T12:30:00Z");
    private static final TriggerDeploymentInput INPUT = new TriggerDeploymentInput(PROJECT, ENVIRONMENT, "main");

    @Mock private DeploymentRepo deployments;
    @Mock private DeploymentStepRepo steps;
    @Mock private IDeploymentStepService stepService;
    @Mock private IDeploymentLogService logService;
    @Mock private ProjectDeploymentValidator remote;
    @Mock private Validator validator;
    @Mock private PlatformTransactionManager transactions;

    private DeploymentServiceImpl service;

    @BeforeEach
    void setUp() {
        lenient().when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        service = new DeploymentServiceImpl(deployments, steps, stepService, logService, remote,
                () -> "dev-user", validator, Clock.fixed(NOW, ZoneOffset.UTC), transactions);
    }

    @Test
    void validatesRemotelyBeforeCreatingAnAtomicPendingAttempt() {
        assignIdentityOnSave();

        var result = service.triggerDeployment(INPUT, ORGANIZATION);

        assertThat(result.deploymentId()).isEqualTo(NEW_ID);
        assertThat(result.organizationId()).isEqualTo(ORGANIZATION);
        assertThat(result.createdBy()).isEqualTo("dev-user");
        assertThat(result.status()).isEqualTo(DeploymentStatus.PENDING);
        assertThat(result.createdAt()).isEqualTo(NOW.toString());
        assertThat(result.commitSha()).isNull();
        assertThat(result.startedAt()).isNull();
        assertThat(result.finishedAt()).isNull();

        var calls = inOrder(remote, transactions, stepService, logService, deployments);
        calls.verify(remote).validate(PROJECT, ENVIRONMENT, ORGANIZATION);
        calls.verify(transactions).getTransaction(any());
        calls.verify(stepService).initializeSteps(any());
        calls.verify(logService).appendInitialLog(any(), eq(LogLevel.INFO), eq("Deployment requested."));
        calls.verify(deployments).saveAndFlush(any());
        calls.verify(transactions).commit(any());
    }

    @ParameterizedTest
    @CsvSource({"NOT_FOUND, Project was not found.", "NOT_FOUND, Environment was not found.",
            "NOT_FOUND, Source repository is not configured.", "DOWNSTREAM_SERVICE_UNAVAILABLE, Project Service is unavailable."})
    void rejectsRemoteFailureWithoutOpeningAWriteTransaction(String code, String message) {
        var failure = code.equals("NOT_FOUND") ? DeploymentApiException.notFound(message) : DeploymentApiException.downstream(message);
        doThrow(failure).when(remote).validate(PROJECT, ENVIRONMENT, ORGANIZATION);

        assertCode(code, () -> service.triggerDeployment(INPUT, ORGANIZATION));

        verifyNoInteractions(transactions, deployments, stepService, logService);
    }

    @Test
    void hidesAnUnownedDeploymentAndDoesNotResolveChildren() {
        when(deployments.findByDeploymentIdAndOrganizationId(ID, ORGANIZATION)).thenReturn(Optional.empty());

        assertCode("NOT_FOUND", () -> service.getDeploymentById(ID, ORGANIZATION));

        verifyNoInteractions(stepService, logService);
    }

    @Test
    void defaultsHistoryPaginationAndSortsWithAnIdentifierTieBreaker() {
        var request = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt", "deploymentId"));
        when(deployments.findAllByOrganizationIdAndProjectId(ORGANIZATION, PROJECT, request)).thenReturn(Page.empty(request));

        var result = service.getDeploymentsByProject(PROJECT, ORGANIZATION, null, null);

        assertThat(result.content()).isEmpty();
        assertThat(result.size()).isEqualTo(20);
    }

    @ParameterizedTest
    @CsvSource({"-1, 20", "0, 0", "0, 101"})
    void rejectsInvalidHistoryPagination(int page, int size) {
        assertCode("BAD_REQUEST", () -> service.getDeploymentsByProject(PROJECT, ORGANIZATION, page, size));
        verifyNoInteractions(deployments);
    }

    @ParameterizedTest
    @EnumSource(value = DeploymentStatus.class, names = {"PENDING", "QUEUED"})
    void cancelsAndLogsOnceEvenIfTheRequestIsRepeated(DeploymentStatus status) {
        var deployment = givenDeployment(status);

        assertThat(service.cancelDeployment(ID, ORGANIZATION).finishedAt()).isEqualTo(NOW.toString());
        assertThat(service.cancelDeployment(ID, ORGANIZATION).status()).isEqualTo(DeploymentStatus.CANCELLED);

        verify(stepService).cancelPendingSteps(deployment);
        verify(logService).appendLog(ID, LogLevel.INFO, "Deployment cancelled.");
    }

    @ParameterizedTest
    @EnumSource(value = DeploymentStatus.class, names = {"BUILDING", "DEPLOYING", "FAILED", "SUCCESS"})
    void rejectsCancellingAfterExecutionBegins(DeploymentStatus status) {
        givenDeployment(status);
        assertCode("INVALID_STATUS_TRANSITION", () -> service.cancelDeployment(ID, ORGANIZATION));
        verifyNoInteractions(stepService, logService);
    }

    @ParameterizedTest
    @CsvSource(value = {"unresolved", "resolved"})
    void retryCreatesANewAttemptAndPreservesOriginalRevisionAndHistory(String originalRevision) {
        var original = givenDeployment(DeploymentStatus.FAILED);
        String expectedSha = originalRevision.equals("resolved") ? SHA : null;
        original.setCommitSha(expectedSha);
        original.setFinishedAt(NOW.minusSeconds(1));
        assignIdentityOnSave();

        var retry = service.retryDeployment(ID, ORGANIZATION);

        assertThat(retry.deploymentId()).isEqualTo(NEW_ID);
        assertThat(retry.commitSha()).isEqualTo(expectedSha);
        assertThat(retry.status()).isEqualTo(DeploymentStatus.PENDING);
        assertThat(retry.finishedAt()).isNull();
        assertThat(original.getStatus()).isEqualTo(DeploymentStatus.FAILED);
        assertThat(original.getFinishedAt()).isEqualTo(NOW.minusSeconds(1));
        verify(remote).validate(PROJECT, ENVIRONMENT, ORGANIZATION);
        verify(logService).appendInitialLog(any(), eq(LogLevel.INFO), eq("Deployment retried from " + ID + "."));
    }

    @Test
    void rejectsRetryForAnAttemptThatHasNotFailed() {
        givenDeployment(DeploymentStatus.SUCCESS);
        assertCode("INVALID_STATUS_TRANSITION", () -> service.retryDeployment(ID, ORGANIZATION));
        verifyNoInteractions(remote, stepService, logService);
    }

    @ParameterizedTest
    @CsvSource({"PENDING, QUEUED", "QUEUED, BUILDING", "BUILDING, DEPLOYING",
            "BUILDING, FAILED", "DEPLOYING, SUCCESS", "DEPLOYING, FAILED"})
    void appliesAllowedWorkerTransitions(DeploymentStatus from, DeploymentStatus to) {
        givenDeployment(from);
        var result = service.transitionStatus(ID, ORGANIZATION, to, to == DeploymentStatus.BUILDING ? SHA : null);

        assertThat(result.status()).isEqualTo(to);
        if (to == DeploymentStatus.BUILDING) {
            assertThat(result.commitSha()).isEqualTo(SHA);
            assertThat(result.startedAt()).isEqualTo(NOW.toString());
        }
        if (to == DeploymentStatus.SUCCESS || to == DeploymentStatus.FAILED) {
            assertThat(result.finishedAt()).isEqualTo(NOW.toString());
        }
    }

    @ParameterizedTest
    @CsvSource({"PENDING, BUILDING", "QUEUED, SUCCESS", "SUCCESS, FAILED", "FAILED, QUEUED", "CANCELLED, QUEUED"})
    void rejectsDisallowedWorkerTransitions(DeploymentStatus from, DeploymentStatus to) {
        givenDeployment(from);
        assertCode("INVALID_STATUS_TRANSITION", () -> service.transitionStatus(ID, ORGANIZATION, to, null));
    }

    @Test
    void cannotBuildWithoutAResolvedCommitOrReplaceThePinnedRevision() {
        var deployment = givenDeployment(DeploymentStatus.QUEUED);
        assertCode("INVALID_STATUS_TRANSITION", () -> service.transitionStatus(ID, ORGANIZATION, DeploymentStatus.BUILDING, null));
        deployment.setCommitSha(SHA);
        assertCode("INVALID_STATUS_TRANSITION", () -> service.transitionStatus(ID, ORGANIZATION, DeploymentStatus.BUILDING, "b".repeat(40)));
        assertThat(service.transitionStatus(ID, ORGANIZATION, DeploymentStatus.BUILDING, null).commitSha()).isEqualTo(SHA);
    }

    @Test
    void rejectsEndingAnAttemptWhileAStepIsRunning() {
        givenDeployment(DeploymentStatus.DEPLOYING);
        when(steps.findAllByDeployment_DeploymentIdAndStatus(ID, DeploymentStepStatus.RUNNING)).thenReturn(List.of(new DeploymentStep()));
        assertCode("INVALID_STATUS_TRANSITION", () -> service.transitionStatus(ID, ORGANIZATION, DeploymentStatus.SUCCESS, null));
    }

    private Deployment givenDeployment(DeploymentStatus status) {
        Deployment deployment = new Deployment();
        deployment.setDeploymentId(ID);
        deployment.setOrganizationId(ORGANIZATION);
        deployment.setProjectId(PROJECT);
        deployment.setEnvironmentId(ENVIRONMENT);
        deployment.setBranch("main");
        deployment.setStatus(status);
        when(deployments.findByDeploymentIdAndOrganizationId(ID, ORGANIZATION)).thenReturn(Optional.of(deployment));
        return deployment;
    }

    private void assignIdentityOnSave() {
        when(deployments.saveAndFlush(any())).thenAnswer(call -> {
            Deployment deployment = call.getArgument(0);
            deployment.setDeploymentId(NEW_ID);
            deployment.setCreatedAt(NOW);
            return deployment;
        });
    }

    private static void assertCode(String code, org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatExceptionOfType(DeploymentApiException.class).isThrownBy(action)
                .satisfies(error -> assertThat(error.code()).isEqualTo(code));
    }
}
