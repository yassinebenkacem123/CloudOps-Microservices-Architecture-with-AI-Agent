package com.cloudOps.deploymentService.repository;

import com.cloudOps.deploymentService.enums.DeploymentStepStatus;
import com.cloudOps.deploymentService.models.Deployment;
import com.cloudOps.deploymentService.models.DeploymentStep;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class DeploymentStepRepoTest {

    @org.springframework.beans.factory.annotation.Autowired
    private EntityManager entityManager;

    @org.springframework.beans.factory.annotation.Autowired
    private DeploymentStepRepo deploymentStepRepo;

    @org.springframework.beans.factory.annotation.Autowired
    private DeploymentRepo deploymentRepo;

    @org.springframework.beans.factory.annotation.Autowired
    private DeploymentLogRepo deploymentLogRepo;

    @BeforeEach
    void setUp() {
        // Delete in dependency order: children first, then parents
        deploymentStepRepo.deleteAll();
        deploymentLogRepo.deleteAll();
        deploymentRepo.deleteAll();
    }

    @Test
    void repositoryIsInitializedBySpring() {
        assertNotNull(deploymentStepRepo);
    }

    @Test
    void persistAndRetrieveDeploymentStep() {
        DeploymentStep step = new DeploymentStep();
        step.setName("Clone source repository");
        step.setStepOrder(1);
        Deployment parent = new Deployment();
        parent.setOrganizationId(UUID.randomUUID());
        parent.setProjectId(UUID.randomUUID());
        parent.setEnvironmentId(UUID.randomUUID());
        parent.setBranch("main");
        parent.setCreatedBy("user-1");
        deploymentRepo.save(parent);
        step.setDeployment(parent);
        deploymentStepRepo.save(step);

        DeploymentStep found = deploymentStepRepo.findById(step.getDeploymentStepId()).orElse(null);
        assertNotNull(found);
        assertEquals("Clone source repository", found.getName());
    }

    @Test
    void uuidIdentifierIsGenerated() {
        Deployment parent = new Deployment();
        parent.setOrganizationId(UUID.randomUUID());
        parent.setProjectId(UUID.randomUUID());
        parent.setEnvironmentId(UUID.randomUUID());
        parent.setBranch("main");
        parent.setCreatedBy("user-1");
        deploymentRepo.save(parent);

        DeploymentStep step = new DeploymentStep();
        step.setName("Build application");
        step.setStepOrder(1);
        step.setDeployment(parent);
        deploymentStepRepo.save(step);

        assertNotNull(step.getDeploymentStepId());
    }

    @Test
    @Transactional
    void persistStepWithParentDeployment() {
        Deployment deployment = new Deployment();
        deployment.setOrganizationId(UUID.randomUUID());
        deployment.setProjectId(UUID.randomUUID());
        deployment.setEnvironmentId(UUID.randomUUID());
        deployment.setBranch("main");
        deployment.setCreatedBy("user-1");
        deploymentRepo.save(deployment);

        DeploymentStep step = new DeploymentStep();
        step.setName("Build application");
        step.setStepOrder(1);
        step.setDeployment(deployment);
        deploymentStepRepo.save(step);

        entityManager.flush();
        entityManager.clear();
        Deployment found = deploymentRepo.findById(deployment.getDeploymentId()).orElse(null);
        assertNotNull(found);
        assertEquals(1, found.getSteps().size());
        assertEquals(step.getDeploymentStepId(), found.getSteps().get(0).getDeploymentStepId());
    }
}
