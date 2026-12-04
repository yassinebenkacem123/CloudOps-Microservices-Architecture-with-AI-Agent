package com.cloudOps.deploymentService.repository;

import com.cloudOps.deploymentService.models.DeploymentStep;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface DeploymentStepRepo extends JpaRepository<DeploymentStep, UUID> {
}