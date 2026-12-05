package com.cloudOps.deploymentService.services.impl;

import com.cloudOps.deploymentService.dto.DeploymentStepResponse;
import com.cloudOps.deploymentService.enums.DeploymentStatus;
import com.cloudOps.deploymentService.enums.DeploymentStepStatus;
import com.cloudOps.deploymentService.exception.DeploymentApiException;
import com.cloudOps.deploymentService.mapper.DeploymentStepMapper;
import com.cloudOps.deploymentService.models.Deployment;
import com.cloudOps.deploymentService.models.DeploymentStep;
import com.cloudOps.deploymentService.repository.DeploymentRepo;
import com.cloudOps.deploymentService.repository.DeploymentStepRepo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeploymentStepServiceImplTest {

    private static final UUID DEPLOYMENT_ID = UUID.randomUUID();
    private static final UUID STEP_ID = UUID.randomUUID();
    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-05T09:00:00Z");

    @Mock
    private DeploymentRepo deployments;
    @Mock
    private DeploymentStepRepo steps;
    @Mock
    private EntityManager entityManager;

    private DeploymentStepServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeploymentStepServiceImpl(
                deployments, steps, new DeploymentStepMapper(), entityManager, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void initializesTheDefaultOrderedStepsExactlyOnce() {
        Deployment deployment = new Deployment();

        service.initializeSteps(deployment);

        assertThat(deployment.getSteps()).extracting(DeploymentStep::getName).containsExactly(
                "Clone repository", "Build application", "Build container image",
                "Deploy application", "Verify application health");
        assertThat(deployment.getSteps()).extracting(DeploymentStep::getStepOrder).containsExactly(1, 2, 3, 4, 5);
        assertThat(deployment.getSteps()).allSatisfy(step -> {
            assertThat(step.getStatus()).isEqualTo(DeploymentStepStatus.PENDING);
            assertThat(step.getDeployment()).isSameAs(deployment);
        });
        assertThatExceptionOfType(DeploymentApiException.class).isThrownBy(() -> service.initializeSteps(deployment));
        assertThat(deployment.getSteps()).hasSize(5);
    }

    @Test
    void listsStepsInRepositoryOrderForTheOwningOrganization() {
        Deployment deployment = new Deployment();
        service.initializeSteps(deployment);
        when(deployments.existsByDeploymentIdAndOrganizationId(DEPLOYMENT_ID, ORGANIZATION_ID)).thenReturn(true);
        when(steps.findAllByDeployment_DeploymentIdOrderByStepOrderAsc(DEPLOYMENT_ID)).thenReturn(deployment.getSteps());

        assertThat(service.getStepsByDeploymentId(DEPLOYMENT_ID, ORGANIZATION_ID))
                .extracting(DeploymentStepResponse::stepOrder).containsExactly(1, 2, 3, 4, 5);
    }

    @Test
    void concealsStepsFromAnotherOrganization() {
        assertThatExceptionOfType(DeploymentApiException.class)
                .isThrownBy(() -> service.getStepsByDeploymentId(DEPLOYMENT_ID, ORGANIZATION_ID))
                .satisfies(error -> assertThat(error.code()).isEqualTo("NOT_FOUND"));
        verifyNoInteractions(steps);
    }

    @Test
    void cancelsPendingStepsWithTheParentFinishedTimestamp() {
        Deployment deployment = new Deployment();
        service.initializeSteps(deployment);
        deployment.setDeploymentId(DEPLOYMENT_ID);
        deployment.setStatus(DeploymentStatus.CANCELLED);
        deployment.setFinishedAt(NOW);
        List<DeploymentStep> pending = deployment.getSteps().subList(1, 5);
        DeploymentStep completed = deployment.getSteps().get(0);
        completed.setStatus(DeploymentStepStatus.SUCCESS);
        when(steps.findAllByDeployment_DeploymentIdAndStatus(DEPLOYMENT_ID, DeploymentStepStatus.PENDING))
                .thenReturn(pending);

        service.cancelPendingSteps(deployment);

        assertThat(pending).allSatisfy(step -> {
            assertThat(step.getStatus()).isEqualTo(DeploymentStepStatus.CANCELLED);
            assertThat(step.getFinishedAt()).isEqualTo(NOW);
        });
        assertThat(completed.getStatus()).isEqualTo(DeploymentStepStatus.SUCCESS);
    }

    @Test
    void startsPendingStepAndLocksTheParentVersion() {
        DeploymentStep step = foundStep(DeploymentStatus.BUILDING, DeploymentStepStatus.PENDING);

        DeploymentStepResponse response = service.startStep(DEPLOYMENT_ID, STEP_ID);

        assertThat(response.status()).isEqualTo(DeploymentStepStatus.RUNNING);
        assertThat(response.startedAt()).isEqualTo(NOW.toString());
        assertThat(response.finishedAt()).isNull();
        verify(entityManager).lock(step.getDeployment(), LockModeType.OPTIMISTIC_FORCE_INCREMENT);
    }

    @Test
    void refusesToStartWhenAnEarlierStepHasNotSucceededOrBeenSkipped() {
        DeploymentStep step = foundStep(DeploymentStatus.BUILDING, DeploymentStepStatus.PENDING);
        when(steps.existsByDeployment_DeploymentIdAndStepOrderLessThanAndStatusNotIn(
                DEPLOYMENT_ID, step.getStepOrder(), List.of(DeploymentStepStatus.SUCCESS, DeploymentStepStatus.SKIPPED)))
                .thenReturn(true);

        assertThatExceptionOfType(DeploymentApiException.class)
                .isThrownBy(() -> service.startStep(DEPLOYMENT_ID, STEP_ID));
        assertThat(step.getStatus()).isEqualTo(DeploymentStepStatus.PENDING);
        verifyNoInteractions(entityManager);
    }

    @ParameterizedTest
    @EnumSource(names = {"SUCCESS", "FAILED"})
    void finishesRunningStep(DeploymentStepStatus target) {
        DeploymentStep step = foundStep(DeploymentStatus.DEPLOYING, DeploymentStepStatus.RUNNING);
        step.setStartedAt(NOW.minusSeconds(10));

        DeploymentStepResponse response = target == DeploymentStepStatus.SUCCESS
                ? service.completeStep(DEPLOYMENT_ID, STEP_ID) : service.failStep(DEPLOYMENT_ID, STEP_ID);

        assertThat(response.status()).isEqualTo(target);
        assertThat(response.startedAt()).isEqualTo(NOW.minusSeconds(10).toString());
        assertThat(response.finishedAt()).isEqualTo(NOW.toString());
    }

    @Test
    void skipsPendingStepWithoutAssigningAStartTime() {
        foundStep(DeploymentStatus.BUILDING, DeploymentStepStatus.PENDING);

        DeploymentStepResponse response = service.skipStep(DEPLOYMENT_ID, STEP_ID);

        assertThat(response.status()).isEqualTo(DeploymentStepStatus.SKIPPED);
        assertThat(response.startedAt()).isNull();
        assertThat(response.finishedAt()).isEqualTo(NOW.toString());
    }

    @Test
    void rejectsChangesToACompletedStep() {
        DeploymentStep step = foundStep(DeploymentStatus.BUILDING, DeploymentStepStatus.SUCCESS);

        assertThatExceptionOfType(DeploymentApiException.class)
                .isThrownBy(() -> service.failStep(DEPLOYMENT_ID, STEP_ID))
                .satisfies(error -> assertThat(error.code()).isEqualTo("INVALID_STATUS_TRANSITION"));
        assertThat(step.getStatus()).isEqualTo(DeploymentStepStatus.SUCCESS);
    }

    @ParameterizedTest
    @EnumSource(names = {"PENDING", "QUEUED", "SUCCESS", "FAILED", "CANCELLED"})
    void rejectsExecutionOutsideOfAnActiveDeployment(DeploymentStatus status) {
        DeploymentStep step = foundStep(status, DeploymentStepStatus.PENDING);

        assertThatExceptionOfType(DeploymentApiException.class)
                .isThrownBy(() -> service.startStep(DEPLOYMENT_ID, STEP_ID));
        assertThat(step.getStatus()).isEqualTo(DeploymentStepStatus.PENDING);
        verifyNoInteractions(entityManager);
    }

    @Test
    void rejectsStepRequestedUnderTheWrongDeployment() {
        assertThatExceptionOfType(DeploymentApiException.class)
                .isThrownBy(() -> service.completeStep(DEPLOYMENT_ID, STEP_ID))
                .satisfies(error -> assertThat(error.code()).isEqualTo("NOT_FOUND"));
        verify(steps).findByDeploymentStepIdAndDeployment_DeploymentId(STEP_ID, DEPLOYMENT_ID);
        verifyNoInteractions(entityManager);
    }

    private DeploymentStep foundStep(DeploymentStatus parentStatus, DeploymentStepStatus stepStatus) {
        Deployment deployment = new Deployment();
        deployment.setDeploymentId(DEPLOYMENT_ID);
        deployment.setStatus(parentStatus);
        DeploymentStep step = new DeploymentStep();
        step.setDeploymentStepId(STEP_ID);
        step.setName("Deploy application");
        step.setStepOrder(4);
        step.setStatus(stepStatus);
        deployment.addStep(step);
        when(steps.findByDeploymentStepIdAndDeployment_DeploymentId(STEP_ID, DEPLOYMENT_ID))
                .thenReturn(Optional.of(step));
        return step;
    }
}
