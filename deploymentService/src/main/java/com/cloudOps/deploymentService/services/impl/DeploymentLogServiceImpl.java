package com.cloudOps.deploymentService.services.impl;

import com.cloudOps.deploymentService.dto.DeploymentLogPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentLogResponse;
import com.cloudOps.deploymentService.enums.LogLevel;
import com.cloudOps.deploymentService.exception.DeploymentApiException;
import com.cloudOps.deploymentService.mapper.DeploymentLogMapper;
import com.cloudOps.deploymentService.models.Deployment;
import com.cloudOps.deploymentService.models.DeploymentLog;
import com.cloudOps.deploymentService.repository.DeploymentLogRepo;
import com.cloudOps.deploymentService.repository.DeploymentRepo;
import com.cloudOps.deploymentService.services.IDeploymentLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DeploymentLogServiceImpl implements IDeploymentLogService {

    private static final int DEFAULT_SIZE = 50;
    private static final Sort LOG_ORDER = Sort.by("timestamp", "deploymentLogId");

    private final DeploymentRepo deploymentRepo;
    private final DeploymentLogRepo logRepo;
    private final DeploymentLogMapper mapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void appendInitialLog(Deployment deployment, LogLevel level, String message) {
        if (deployment.getDeploymentId() != null) {
            throw DeploymentApiException.conflict("The initial log must be attached to a new deployment");
        }
        deployment.addLog(newLog(level, message));
    }

    @Override
    @Transactional
    public DeploymentLogResponse appendLog(UUID deploymentId, LogLevel level, String message) {
        DeploymentLog log = newLog(level, message);
        Deployment deployment = deploymentRepo.findById(deploymentId)
                .orElseThrow(() -> DeploymentApiException.notFound("Deployment was not found"));
        log.setDeployment(deployment);
        return mapper.toResponse(logRepo.save(log));
    }

    @Override
    @Transactional(readOnly = true)
    public DeploymentLogPageResponse getLogsByDeploymentId(
            UUID deploymentId, UUID organizationId, Integer page, Integer size) {
        PageRequest pageable = Pagination.page(page, size, DEFAULT_SIZE, LOG_ORDER);
        if (!deploymentRepo.existsByDeploymentIdAndOrganizationId(deploymentId, organizationId)) {
            throw DeploymentApiException.notFound("Deployment was not found");
        }
        return mapper.toPageResponse(logRepo.findAllByDeployment_DeploymentId(deploymentId, pageable));
    }

    private DeploymentLog newLog(LogLevel level, String message) {
        if (level == null || message == null || message.isBlank()) {
            throw DeploymentApiException.badRequest("A log level and nonblank message are required");
        }
        return new DeploymentLog(level, message);
    }
}
