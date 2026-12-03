package com.cloudOps.deploymentService.models;

import com.cloudOps.deploymentService.enums.DeploymentStatus;
import com.cloudOps.deploymentService.enums.DeploymentStepStatus;
import com.cloudOps.deploymentService.enums.LogLevel;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class DeploymentModelIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void cleanDatabase() {
        executeInTransaction(em -> {
            em.createQuery("delete from DeploymentLog").executeUpdate();
            em.createQuery("delete from DeploymentStep").executeUpdate();
            em.createQuery("delete from Deployment").executeUpdate();
        });
    }

    @Test
    void deploymentDefaultsToPendingStatus() {
        Deployment deployment = new Deployment();

        assertEquals(DeploymentStatus.PENDING, deployment.getStatus());
        assertTrue(deployment.getSteps().isEmpty());
        assertTrue(deployment.getLogs().isEmpty());
    }

    @Test
    void deploymentStepDefaultsToPendingStatus() {
        DeploymentStep step = new DeploymentStep();

        assertEquals(DeploymentStepStatus.PENDING, step.getStatus());
    }

    @Test
    void helperMethodsMaintainBidirectionalConsistency() {
        Deployment deployment = newDeployment();
        DeploymentStep step = newStep(1, "Clone source repository");
        DeploymentLog log = new DeploymentLog(LogLevel.INFO, "deployment created");

        deployment.addStep(step);
        deployment.addLog(log);

        assertSame(deployment, step.getDeployment());
        assertSame(deployment, log.getDeployment());
        assertTrue(deployment.getSteps().contains(step));
        assertTrue(deployment.getLogs().contains(log));
    }

    @Test
    void persistsDeploymentWithGeneratedIdAndAuditTimestamps() {
        Deployment deployment = newDeployment();

        executeInTransaction(em -> em.persist(deployment));

        assertNotNull(deployment.getDeploymentId());

        read(em -> {
            Deployment reloaded = em.find(Deployment.class, deployment.getDeploymentId());
            assertNotNull(reloaded);
            assertEquals(DeploymentStatus.PENDING, reloaded.getStatus());
            assertNotNull(reloaded.getCreatedAt());
            assertNotNull(reloaded.getVersion());
            assertNull(reloaded.getStartedAt());
            assertNull(reloaded.getFinishedAt());
            return null;
        });
    }

    @Test
    void persistsStepsAndLogsWithGeneratedIdsAndRelationships() {
        Deployment deployment = newDeployment();
        DeploymentStep step = newStep(1, "Clone source repository");
        DeploymentLog log = new DeploymentLog(LogLevel.INFO, "started");
        deployment.addStep(step);
        deployment.addLog(log);

        executeInTransaction(em -> em.persist(deployment));

        assertNotNull(step.getDeploymentStepId());
        assertNotNull(log.getDeploymentLogId());

        read(em -> {
            Deployment reloaded = em.find(Deployment.class, deployment.getDeploymentId());
            assertEquals(1, reloaded.getSteps().size());
            assertEquals(1, reloaded.getLogs().size());
            assertEquals(step.getDeploymentStepId(), reloaded.getSteps().get(0).getDeploymentStepId());
            assertEquals(DeploymentStepStatus.PENDING, reloaded.getSteps().get(0).getStatus());
            assertEquals(log.getDeploymentLogId(), reloaded.getLogs().get(0).getDeploymentLogId());
            assertEquals(LogLevel.INFO, reloaded.getLogs().get(0).getLevel());
            assertNotNull(reloaded.getLogs().get(0).getTimestamp());
            return null;
        });
    }

    @Test
    void removingStepFromCollectionDoesNotDeleteIt() {
        Deployment deployment = newDeployment();
        DeploymentStep step = newStep(1, "Clone source repository");
        deployment.addStep(step);
        executeInTransaction(em -> em.persist(deployment));

        UUID stepId = step.getDeploymentStepId();

        executeInTransaction(em -> {
            Deployment managed = em.find(Deployment.class, deployment.getDeploymentId());
            managed.getSteps().clear();
            em.flush();
        });

        read(em -> {
            assertNotNull(em.find(DeploymentStep.class, stepId));
            return null;
        });
    }

    @Test
    void rejectsDuplicateStepOrderWithinDeployment() {
        Deployment deployment = newDeployment();
        deployment.addStep(newStep(1, "Clone source repository"));
        deployment.addStep(newStep(1, "Build application"));

        assertConstraintViolation(() -> executeInTransaction(em -> em.persist(deployment)));
    }

    @Test
    void rejectsNonPositiveStepOrder() {
        Deployment deployment = newDeployment();
        deployment.addStep(newStep(0, "Clone source repository"));

        assertConstraintViolation(() -> executeInTransaction(em -> em.persist(deployment)));
    }

    @Test
    void rejectsMissingRequiredBranch() {
        Deployment deployment = newDeployment();
        deployment.setBranch(null);

        assertConstraintViolation(() -> executeInTransaction(em -> em.persist(deployment)));
    }

    @Test
    void rejectsMissingLogMessage() {
        Deployment deployment = newDeployment();
        deployment.addLog(new DeploymentLog(LogLevel.INFO, null));

        assertConstraintViolation(() -> executeInTransaction(em -> em.persist(deployment)));
    }

    @Test
    void persistsEnumsAsStrings() {
        Deployment deployment = newDeployment();
        deployment.setStatus(DeploymentStatus.BUILDING);
        DeploymentStep step = newStep(1, "Build application");
        step.setStatus(DeploymentStepStatus.RUNNING);
        DeploymentLog log = new DeploymentLog(LogLevel.WARN, "warning");
        deployment.addStep(step);
        deployment.addLog(log);

        executeInTransaction(em -> em.persist(deployment));

        read(em -> {
            Object status = em.createNativeQuery("select status from deployments where deployment_id = :id")
                    .setParameter("id", deployment.getDeploymentId())
                    .getSingleResult();
            Object stepStatus = em.createNativeQuery("select status from deployment_steps where deployment_step_id = :id")
                    .setParameter("id", step.getDeploymentStepId())
                    .getSingleResult();
            Object level = em.createNativeQuery("select level from deployment_logs where deployment_log_id = :id")
                    .setParameter("id", log.getDeploymentLogId())
                    .getSingleResult();

            assertEquals("BUILDING", status);
            assertEquals("RUNNING", stepStatus);
            assertEquals("WARN", level);
            return null;
        });
    }

    @Test
    void persistsLongLogMessageUsingPostgresText() {
        String longMessage = "x".repeat(100_000);
        Deployment deployment = newDeployment();
        DeploymentLog log = new DeploymentLog(LogLevel.DEBUG, longMessage);
        deployment.addLog(log);

        executeInTransaction(em -> em.persist(deployment));

        read(em -> {
            DeploymentLog reloaded = em.find(DeploymentLog.class, log.getDeploymentLogId());
            assertEquals(longMessage, reloaded.getMessage());

            String dataType = (String) em.createNativeQuery(
                            "select data_type from information_schema.columns " +
                                    "where table_name = 'deployment_logs' and column_name = 'message'")
                    .getSingleResult();
            assertEquals("text", dataType);
            return null;
        });
    }

    @Test
    void optimisticLockingRejectsStaleUpdate() {
        Deployment deployment = newDeployment();
        executeInTransaction(em -> em.persist(deployment));
        UUID deploymentId = deployment.getDeploymentId();

        EntityManager firstManager = entityManagerFactory.createEntityManager();
        EntityManager secondManager = entityManagerFactory.createEntityManager();
        try {
            firstManager.getTransaction().begin();
            Deployment first = firstManager.find(Deployment.class, deploymentId);

            secondManager.getTransaction().begin();
            Deployment second = secondManager.find(Deployment.class, deploymentId);

            first.setStatus(DeploymentStatus.QUEUED);
            firstManager.getTransaction().commit();

            second.setStatus(DeploymentStatus.CANCELLED);
            RuntimeException failure = assertThrows(RuntimeException.class,
                    () -> secondManager.getTransaction().commit());

            assertTrue(causeChainContains(failure, OptimisticLockException.class),
                    () -> "Expected OptimisticLockException, got: " + failure);
        } finally {
            if (firstManager.getTransaction().isActive()) {
                firstManager.getTransaction().rollback();
            }
            if (secondManager.getTransaction().isActive()) {
                secondManager.getTransaction().rollback();
            }
            firstManager.close();
            secondManager.close();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void createsExpectedIndexesAndUniqueConstraint() {
        List<String> indexNames = read(em -> (List<String>) em.createNativeQuery(
                        "select indexname from pg_indexes " +
                                "where tablename in ('deployments', 'deployment_steps', 'deployment_logs')")
                .getResultList());

        assertTrue(indexNames.containsAll(List.of(
                "idx_deployments_organization_id",
                "idx_deployments_organization_project_created",
                "idx_deployments_environment_id",
                "idx_deployments_status",
                "idx_deployment_logs_deployment_timestamp",
                "uk_deployment_steps_deployment_order"
        )), () -> "Missing indexes. Found: " + indexNames);

        String uniqueIndexDefinition = (String) read(em -> em.createNativeQuery(
                        "select indexdef from pg_indexes where indexname = 'uk_deployment_steps_deployment_order'")
                .getSingleResult());

        assertTrue(uniqueIndexDefinition.toUpperCase().contains("UNIQUE"));
        assertTrue(uniqueIndexDefinition.contains("deployment_id"));
        assertTrue(uniqueIndexDefinition.contains("step_order"));
    }

    @Test
    void generatedIdsAreUnique() {
        Deployment first = newDeployment();
        Deployment second = newDeployment();

        executeInTransaction(em -> {
            em.persist(first);
            em.persist(second);
        });

        assertNotEquals(first.getDeploymentId(), second.getDeploymentId());
    }

    private Deployment newDeployment() {
        Deployment deployment = new Deployment();
        deployment.setOrganizationId(UUID.randomUUID());
        deployment.setProjectId(UUID.randomUUID());
        deployment.setEnvironmentId(UUID.randomUUID());
        deployment.setBranch("main");
        deployment.setCreatedBy("user-1");
        return deployment;
    }

    private DeploymentStep newStep(int order, String name) {
        DeploymentStep step = new DeploymentStep();
        step.setStepOrder(order);
        step.setName(name);
        return step;
    }

    private void assertConstraintViolation(Runnable action) {
        PersistenceException failure = assertThrows(PersistenceException.class, action::run);
        assertTrue(isConstraintViolation(failure), () -> "Expected constraint violation, got: " + failure);
    }

    private boolean isConstraintViolation(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof org.hibernate.exception.ConstraintViolationException) {
                return true;
            }
            if (current instanceof org.hibernate.PropertyValueException) {
                return true;
            }
            if (current instanceof SQLException sqlException) {
                String state = sqlException.getSQLState();
                if ("23505".equals(state) || "23502".equals(state) || "23514".equals(state)) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private boolean causeChainContains(Throwable throwable, Class<? extends Throwable> type) {
        Throwable current = throwable;
        while (current != null) {
            if (type.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private void executeInTransaction(Consumer<EntityManager> work) {
        EntityManager entityManager = entityManagerFactory.createEntityManager();
        EntityTransaction transaction = entityManager.getTransaction();
        try {
            transaction.begin();
            work.accept(entityManager);
            transaction.commit();
        } catch (RuntimeException exception) {
            if (transaction.isActive()) {
                transaction.rollback();
            }
            throw exception;
        } finally {
            entityManager.close();
        }
    }

    private <T> T read(Function<EntityManager, T> work) {
        EntityManager entityManager = entityManagerFactory.createEntityManager();
        try {
            return work.apply(entityManager);
        } finally {
            entityManager.close();
        }
    }
}
