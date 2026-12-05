package com.cloudOps.deploymentService.repository;

import com.cloudOps.deploymentService.models.Deployment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface DeploymentRepo extends JpaRepository<Deployment, UUID> {

    Optional<Deployment> findByDeploymentIdAndOrganizationId(UUID deploymentId, UUID organizationId);

    boolean existsByDeploymentIdAndOrganizationId(UUID deploymentId, UUID organizationId);

    Page<Deployment> findAllByOrganizationIdAndProjectId(UUID organizationId, UUID projectId, Pageable pageable);
}
