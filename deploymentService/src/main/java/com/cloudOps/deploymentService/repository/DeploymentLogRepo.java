package com.cloudOps.deploymentService.repository;

import com.cloudOps.deploymentService.models.DeploymentLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface DeploymentLogRepo extends JpaRepository<DeploymentLog, UUID> {

    Page<DeploymentLog> findAllByDeployment_DeploymentId(UUID deploymentId, Pageable pageable);
}
