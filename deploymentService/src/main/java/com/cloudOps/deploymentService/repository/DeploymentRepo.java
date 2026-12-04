package com.cloudOps.deploymentService.repository;

import com.cloudOps.deploymentService.models.Deployment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface DeploymentRepo extends JpaRepository<Deployment, UUID> {
}