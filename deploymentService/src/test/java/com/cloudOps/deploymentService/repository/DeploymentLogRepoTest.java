package com.cloudOps.deploymentService.repository;

import com.cloudOps.deploymentService.enums.LogLevel;
import com.cloudOps.deploymentService.models.Deployment;
import com.cloudOps.deploymentService.models.DeploymentLog;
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
class DeploymentLogRepoTest {

    @org.springframework.beans.factory.annotation.Autowired
    private EntityManager entityManager;

    @org.springframework.beans.factory.annotation.Autowired
    private DeploymentLogRepo deploymentLogRepo;

    @org.springframework.beans.factory.annotation.Autowired
    private DeploymentRepo deploymentRepo;

    @org.springframework.beans.factory.annotation.Autowired
    private DeploymentStepRepo deploymentStepRepo;

    @BeforeEach
    void setUp() {
        // Delete in dependency order: children first, then parents
        deploymentLogRepo.deleteAll();
        deploymentStepRepo.deleteAll();
        deploymentRepo.deleteAll();
    }

    @Test
    void repositoryIsInitializedBySpring() {
        assertNotNull(deploymentLogRepo);
    }

    @Test
    void persistAndRetrieveDeploymentLog() {
        Deployment deployment = new Deployment();
        deployment.setOrganizationId(UUID.randomUUID());
        deployment.setProjectId(UUID.randomUUID());
        deployment.setEnvironmentId(UUID.randomUUID());
        deployment.setBranch("main");
        deployment.setCreatedBy("user-1");
        deploymentRepo.save(deployment);

        DeploymentLog log = new DeploymentLog(LogLevel.INFO, "deployment started");
        log.setDeployment(deployment);
        deploymentLogRepo.save(log);

        DeploymentLog found = deploymentLogRepo.findById(log.getDeploymentLogId()).orElse(null);
        assertNotNull(found);
        assertEquals("deployment started", found.getMessage());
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

        DeploymentLog log = new DeploymentLog(LogLevel.DEBUG, "test message");
        log.setDeployment(deployment);
        deploymentLogRepo.save(log);

        DeploymentLog found = deploymentLogRepo.findById(log.getDeploymentLogId()).orElse(null);
        assertNotNull(found);
        assertNotNull(found.getTimestamp());
    }

    @Test
    @Transactional
    void persistLogWithParentDeployment() {
        Deployment deployment = new Deployment();
        deployment.setOrganizationId(UUID.randomUUID());
        deployment.setProjectId(UUID.randomUUID());
        deployment.setEnvironmentId(UUID.randomUUID());
        deployment.setBranch("main");
        deployment.setCreatedBy("user-1");
        deploymentRepo.save(deployment);

        DeploymentLog log = new DeploymentLog(LogLevel.INFO, "deployment started");
        log.setDeployment(deployment);
        deploymentLogRepo.save(log);

        entityManager.flush();
        entityManager.clear();
        Deployment found = deploymentRepo.findById(deployment.getDeploymentId()).orElse(null);
        assertNotNull(found);
        assertEquals(1, found.getLogs().size());
        assertEquals(log.getDeploymentLogId(), found.getLogs().get(0).getDeploymentLogId());
    }
}
