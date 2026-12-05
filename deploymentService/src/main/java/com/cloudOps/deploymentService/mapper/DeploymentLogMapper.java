package com.cloudOps.deploymentService.mapper;

import com.cloudOps.deploymentService.dto.DeploymentLogPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentLogResponse;
import com.cloudOps.deploymentService.models.DeploymentLog;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
public class DeploymentLogMapper {

    public DeploymentLogResponse toResponse(DeploymentLog log) {
        return new DeploymentLogResponse(log.getDeploymentLogId(), log.getLevel(), log.getMessage(),
                Objects.toString(log.getTimestamp(), null));
    }

    public DeploymentLogPageResponse toPageResponse(Page<DeploymentLog> page) {
        return new DeploymentLogPageResponse(page.map(this::toResponse).getContent(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages(),
                page.hasNext(), page.hasPrevious());
    }
}
