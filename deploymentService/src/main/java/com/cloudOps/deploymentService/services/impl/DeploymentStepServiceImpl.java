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
import com.cloudOps.deploymentService.services.IDeploymentStepService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DeploymentStepServiceImpl implements IDeploymentStepService {

    private static final List<String> DEFAULT_STEPS = List.of(
            "Clone repository",
            "Build application",
            "Build container image",
            "Deploy application",
            "Verify application health"
    );

    private final DeploymentRepo deploymentRepo;
    private final DeploymentStepRepo stepRepo;
    private final DeploymentStepMapper mapper;
    private final EntityManager entityManager;
    private final Clock clock;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void initializeSteps(Deployment deployment) {
        if (deployment.getDeploymentId() != null || !deployment.getSteps().isEmpty()) {
            throw DeploymentApiException.conflict("Steps can only be initialized once for a new deployment");
        }

        for (int index = 0; index < DEFAULT_STEPS.size(); index++) {
            DeploymentStep step = new DeploymentStep();
            step.setName(DEFAULT_STEPS.get(index));
            step.setStepOrder(index + 1);
            deployment.addStep(step);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeploymentStepResponse> getStepsByDeploymentId(UUID deploymentId, UUID organizationId) {
        if (!deploymentRepo.existsByDeploymentIdAndOrganizationId(deploymentId, organizationId)) {
            throw DeploymentApiException.notFound("Deployment was not found");
        }
        return stepRepo.findAllByDeployment_DeploymentIdOrderByStepOrderAsc(deploymentId).stream()
                .map(mapper::toResponse)
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelPendingSteps(Deployment deployment) {
        if (deployment.getStatus() != DeploymentStatus.CANCELLED || deployment.getFinishedAt() == null) {
            throw DeploymentApiException.transition("Deployment must be cancelled before cancelling its pending steps");
        }

        for (DeploymentStep step : stepRepo.findAllByDeployment_DeploymentIdAndStatus(
                deployment.getDeploymentId(), DeploymentStepStatus.PENDING)) {
            step.setStatus(DeploymentStepStatus.CANCELLED);
            step.setFinishedAt(deployment.getFinishedAt());
        }
    }

    @Override
    @Transactional
    public DeploymentStepResponse startStep(UUID deploymentId, UUID stepId) {
        return transition(deploymentId, stepId, DeploymentStepStatus.PENDING, DeploymentStepStatus.RUNNING);
    }

    @Override
    @Transactional
    public DeploymentStepResponse completeStep(UUID deploymentId, UUID stepId) {
        return transition(deploymentId, stepId, DeploymentStepStatus.RUNNING, DeploymentStepStatus.SUCCESS);
    }

    @Override
    @Transactional
    public DeploymentStepResponse failStep(UUID deploymentId, UUID stepId) {
        return transition(deploymentId, stepId, DeploymentStepStatus.RUNNING, DeploymentStepStatus.FAILED);
    }

    @Override
    @Transactional
    public DeploymentStepResponse skipStep(UUID deploymentId, UUID stepId) {
        return transition(deploymentId, stepId, DeploymentStepStatus.PENDING, DeploymentStepStatus.SKIPPED);
    }

    private DeploymentStepResponse transition(
            UUID deploymentId, UUID stepId, DeploymentStepStatus expected, DeploymentStepStatus target) {
        DeploymentStep step = stepRepo.findByDeploymentStepIdAndDeployment_DeploymentId(stepId, deploymentId)
                .orElseThrow(() -> DeploymentApiException.notFound("Deployment step was not found"));
        Deployment deployment = step.getDeployment();
        if (deployment.getStatus() != DeploymentStatus.BUILDING && deployment.getStatus() != DeploymentStatus.DEPLOYING) {
            throw DeploymentApiException.transition("Steps can only change while the deployment is running");
        }
        if (step.getStatus() != expected) {
            throw DeploymentApiException.transition("Cannot change step from " + step.getStatus() + " to " + target);
        }
        if (target == DeploymentStepStatus.RUNNING && stepRepo
                .existsByDeployment_DeploymentIdAndStepOrderLessThanAndStatusNotIn(
                        deploymentId, step.getStepOrder(),
                        List.of(DeploymentStepStatus.SUCCESS, DeploymentStepStatus.SKIPPED))) {
            throw DeploymentApiException.transition("Previous steps must finish successfully or be skipped first");
        }
        entityManager.lock(deployment, LockModeType.OPTIMISTIC_FORCE_INCREMENT);

        Instant now = clock.instant();
        step.setStatus(target);
        if (target == DeploymentStepStatus.RUNNING) {
            step.setStartedAt(now);
        } else {
            step.setFinishedAt(now);
        }
        return mapper.toResponse(step);
    }
}
