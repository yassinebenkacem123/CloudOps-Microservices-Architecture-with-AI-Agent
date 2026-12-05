package com.cloudOps.deploymentService.services.impl;

import com.cloudOps.deploymentService.client.ProjectDeploymentValidator;
import com.cloudOps.deploymentService.dto.DeploymentPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentResponse;
import com.cloudOps.deploymentService.dto.TriggerDeploymentInput;
import com.cloudOps.deploymentService.enums.DeploymentStatus;
import com.cloudOps.deploymentService.enums.DeploymentStepStatus;
import com.cloudOps.deploymentService.enums.LogLevel;
import com.cloudOps.deploymentService.exception.DeploymentApiException;
import com.cloudOps.deploymentService.mapper.DeploymentMapper;
import com.cloudOps.deploymentService.models.Deployment;
import com.cloudOps.deploymentService.repository.DeploymentRepo;
import com.cloudOps.deploymentService.repository.DeploymentStepRepo;
import com.cloudOps.deploymentService.services.DeploymentIdentityProvider;
import com.cloudOps.deploymentService.services.IDeploymentLogService;
import com.cloudOps.deploymentService.services.IDeploymentService;
import com.cloudOps.deploymentService.services.IDeploymentStepService;
import jakarta.validation.Validator;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class DeploymentServiceImpl implements IDeploymentService {

    private static final Sort HISTORY_SORT = Sort.by(Sort.Direction.DESC, "createdAt", "deploymentId");
    private static final Pattern COMMIT_SHA = Pattern.compile("[0-9a-fA-F]{40}(?:[0-9a-fA-F]{24})?");

    private final DeploymentRepo deployments;
    private final DeploymentStepRepo steps;
    private final IDeploymentStepService stepService;
    private final IDeploymentLogService logService;
    private final ProjectDeploymentValidator projectValidator;
    private final DeploymentIdentityProvider identity;
    private final Validator validator;
    private final Clock clock;
    private final TransactionTemplate writeTransaction;
    private final TransactionTemplate readTransaction;

    public DeploymentServiceImpl(DeploymentRepo deployments, DeploymentStepRepo steps, IDeploymentStepService stepService,
                                 IDeploymentLogService logService, ProjectDeploymentValidator projectValidator,
                                 DeploymentIdentityProvider identity, Validator validator, Clock clock,
                                 PlatformTransactionManager transactionManager) {
        this.deployments = deployments;
        this.steps = steps;
        this.stepService = stepService;
        this.logService = logService;
        this.projectValidator = projectValidator;
        this.identity = identity;
        this.validator = validator;
        this.clock = clock;
        this.writeTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public DeploymentResponse triggerDeployment(TriggerDeploymentInput input, UUID organizationId) {
        requireOrganization(organizationId);
        if (input == null || !validator.validate(input).isEmpty()) {
            throw DeploymentApiException.badRequest("A project, an environment and a nonblank branch of at most 255 characters are required.");
        }
        projectValidator.validate(input.projectId(), input.environmentId(), organizationId);
        return createAttempt(input, organizationId, null, "Deployment requested.");
    }

    @Override
    @Transactional(readOnly = true)
    public DeploymentResponse getDeploymentById(UUID deploymentId, UUID organizationId) {
        return DeploymentMapper.toResponse(findDeployment(deploymentId, organizationId));
    }

    @Override
    @Transactional(readOnly = true)
    public DeploymentPageResponse getDeploymentsByProject(UUID projectId, UUID organizationId, Integer page, Integer size) {
        requireOrganization(organizationId);
        if (projectId == null) {
            throw DeploymentApiException.badRequest("Project ID is required.");
        }
        return DeploymentMapper.toPage(deployments.findAllByOrganizationIdAndProjectId(
                organizationId, projectId, Pagination.page(page, size, 20, HISTORY_SORT)));
    }

    @Override
    @Transactional
    public DeploymentResponse cancelDeployment(UUID deploymentId, UUID organizationId) {
        Deployment deployment = findDeployment(deploymentId, organizationId);
        if (deployment.getStatus() != DeploymentStatus.CANCELLED) {
            applyTransition(deployment, DeploymentStatus.CANCELLED, null);
        }
        return DeploymentMapper.toResponse(deployment);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public DeploymentResponse retryDeployment(UUID deploymentId, UUID organizationId) {
        DeploymentResponse previous = readTransaction.execute(
                transaction -> DeploymentMapper.toResponse(findDeployment(deploymentId, organizationId)));
        if (previous.status() != DeploymentStatus.FAILED) {
            throw DeploymentApiException.transition("Only a failed deployment can be retried.");
        }
        projectValidator.validate(previous.projectId(), previous.environmentId(), organizationId);
        TriggerDeploymentInput input = new TriggerDeploymentInput(previous.projectId(), previous.environmentId(), previous.branch());
        return createAttempt(input, organizationId, previous.commitSha(), "Deployment retried from " + deploymentId + ".");
    }

    @Override
    @Transactional
    public DeploymentResponse transitionStatus(UUID deploymentId, UUID organizationId, DeploymentStatus target, String commitSha) {
        if (target == null || (target != DeploymentStatus.BUILDING && commitSha != null)) {
            throw DeploymentApiException.badRequest("A target status is required and a revision can only be supplied for BUILDING.");
        }
        Deployment deployment = findDeployment(deploymentId, organizationId);
        applyTransition(deployment, target, commitSha);
        return DeploymentMapper.toResponse(deployment);
    }

    private DeploymentResponse createAttempt(TriggerDeploymentInput input, UUID organizationId, String commitSha, String message) {
        String actor = identity.currentActor();
        return writeTransaction.execute(transaction -> {
            Deployment deployment = new Deployment();
            deployment.setOrganizationId(organizationId);
            deployment.setProjectId(input.projectId());
            deployment.setEnvironmentId(input.environmentId());
            deployment.setBranch(input.branch());
            deployment.setCreatedBy(actor);
            deployment.setCommitSha(commitSha);
            stepService.initializeSteps(deployment);
            logService.appendInitialLog(deployment, LogLevel.INFO, message);
            return DeploymentMapper.toResponse(deployments.saveAndFlush(deployment));
        });
    }

    private Deployment findDeployment(UUID deploymentId, UUID organizationId) {
        requireOrganization(organizationId);
        if (deploymentId == null) {
            throw DeploymentApiException.badRequest("Deployment ID is required.");
        }
        return deployments.findByDeploymentIdAndOrganizationId(deploymentId, organizationId)
                .orElseThrow(() -> DeploymentApiException.notFound("Deployment was not found."));
    }

    private void applyTransition(Deployment deployment, DeploymentStatus target, String commitSha) {
        if (!canTransition(deployment.getStatus(), target)) {
            throw DeploymentApiException.transition("Cannot transition deployment from " + deployment.getStatus() + " to " + target + ".");
        }
        Instant now = clock.instant();
        if (target == DeploymentStatus.BUILDING) {
            String existing = deployment.getCommitSha();
            String resolved = commitSha == null ? existing : commitSha;
            if (resolved == null || !COMMIT_SHA.matcher(resolved).matches()) {
                throw DeploymentApiException.transition("A resolved commit SHA is required to start a build.");
            }
            if (existing != null && !existing.equalsIgnoreCase(resolved)) {
                throw DeploymentApiException.transition("A deployment's resolved commit cannot be replaced.");
            }
            deployment.setCommitSha(resolved);
            deployment.setStartedAt(now);
        }
        if (target == DeploymentStatus.SUCCESS || target == DeploymentStatus.FAILED) {
            if (!steps.findAllByDeployment_DeploymentIdAndStatus(deployment.getDeploymentId(), DeploymentStepStatus.RUNNING).isEmpty()) {
                throw DeploymentApiException.transition("Finish the running deployment step before ending the deployment.");
            }
            deployment.setFinishedAt(now);
        }
        deployment.setStatus(target);
        if (target == DeploymentStatus.CANCELLED) {
            deployment.setFinishedAt(now);
            stepService.cancelPendingSteps(deployment);
            logService.appendLog(deployment.getDeploymentId(), LogLevel.INFO, "Deployment cancelled.");
        }
        deployments.flush();
    }

    private static boolean canTransition(DeploymentStatus current, DeploymentStatus target) {
        return switch (current) {
            case PENDING -> target == DeploymentStatus.QUEUED || target == DeploymentStatus.CANCELLED;
            case QUEUED -> target == DeploymentStatus.BUILDING || target == DeploymentStatus.CANCELLED;
            case BUILDING -> target == DeploymentStatus.DEPLOYING || target == DeploymentStatus.FAILED;
            case DEPLOYING -> target == DeploymentStatus.SUCCESS || target == DeploymentStatus.FAILED;
            case SUCCESS, FAILED, CANCELLED -> false;
        };
    }

    private static void requireOrganization(UUID organizationId) {
        if (organizationId == null) {
            throw DeploymentApiException.badRequest("Organization ID is required.");
        }
    }
}
