package com.cloudOps.deploymentService.repository;

import com.cloudOps.deploymentService.enums.DeploymentStepStatus;
import com.cloudOps.deploymentService.models.DeploymentStep;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DeploymentStepRepo extends JpaRepository<DeploymentStep, UUID> {

    List<DeploymentStep> findAllByDeployment_DeploymentIdOrderByStepOrderAsc(UUID deploymentId);

    Optional<DeploymentStep> findByDeploymentStepIdAndDeployment_DeploymentId(UUID stepId, UUID deploymentId);

    List<DeploymentStep> findAllByDeployment_DeploymentIdAndStatus(UUID deploymentId, DeploymentStepStatus status);

    boolean existsByDeployment_DeploymentIdAndStepOrderLessThanAndStatusNotIn(
            UUID deploymentId, int stepOrder, Collection<DeploymentStepStatus> allowedStatuses);
}
