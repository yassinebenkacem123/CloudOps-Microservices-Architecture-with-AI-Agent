package com.cloudOps.deploymentService.repository;

import com.cloudOps.deploymentService.models.Deployment;
import com.cloudOps.deploymentService.models.DeploymentStep;
import com.cloudOps.deploymentService.models.DeploymentLog;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import jakarta.annotation.PostConstruct;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class DeploymentRepoTest {

    @org.springframework.beans.factory.annotation.Autowired
    private DeploymentRepo deploymentRepo;

    @org.springframework.beans.factory.annotation.Autowired
    private DeploymentStepRepo deploymentStepRepo;

    @org.springframework.beans.factory.annotationAutowired
    private DeploymentLogRepo deploymentLogRepo;

    @org.springframework.beans.factory.annotation.Autowired
    private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        // Delete in dependency order: children first, then parents
        deploymentStepRepo.deleteAll();
        deploymentLogRepo.deleteAll();
        deploymentRepo.deleteAll();
    }

    @Test
    void repositoryIsInitializedBySpring() {
        assertNotNull(deploymentRepo);
    }

    @Test
    void persistAndRetrieveDeployment() {
        Deployment deployment = new Deployment();
        deployment.setOrganizationId(UUID.randomUUID());
        deployment.setProjectId(UUID.randomUUID());
        deployment.setEnvironmentId(UUID.randomUUID());
        deployment.setBranch("main");
        deployment.setCreatedBy("user-1");
        deploymentRepo.save(deployment);

        Deployment found = deploymentRepo.findById(deployment.getDeploymentId()).orElse(null);
        assertNotNull(found);
        assertEquals("main", found.getBranch());
    }

    @Test
    void uuidIdentifierIsGenerated() {
        Deployment deployment = new Deployment();
        deployment.setOrganizationId(UUID.randomUUID());
        deployment.setProjectId(UUID.randomUUID());
        deployment.setEnvironmentId(UUID.randomUUID());
        deployment.setBranch("main");
        deployment.setCreatedBy("user-1");
        deploymentRepo.save(deployment);

        Deployment found = deploymentRepo.findById(deployment.getDeploymentId()).orElse(null);
        assertNotNull(found);
        assertNotNull(found.getCreatedAt());
    }

    @Test
    void entityRelationshipsPreserved() {
        DeploymentStep step = new DeploymentStep();
        step.setName("Test step");
        step.setStepOrder(1);

        Deployment deployment = new Deployment();
        deployment.setOrganizationId(UUID.randomUUID());
        deployment.setProjectId(UUID.randomUUID());
        deployment.setEnvironmentId(UUID.randomUUID());
        deployment.setBranch("main");
        deployment.setCreatedBy("user-1");
        deployment.addStep(step);
        deploymentRepo.save(deployment);

        // Reload from database and refresh to initialize lazy collection
        Deployment found = deploymentRepo.findById(deployment.getDeploymentId()).orElse(null);
        assertNotNull(found);
        entityManager.refresh(found);
        assertEquals(1, found.getSteps().size());
    }
}