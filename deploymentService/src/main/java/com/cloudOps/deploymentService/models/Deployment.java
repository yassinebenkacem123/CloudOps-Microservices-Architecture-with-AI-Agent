package com.cloudOps.deploymentService.models;

import com.cloudOps.deploymentService.enums.DeploymentStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A single deployment attempt for a project environment.
 *
 * <p>Allowed status transitions for the future service layer:
 * PENDING -> QUEUED, PENDING -> CANCELLED, QUEUED -> BUILDING,
 * QUEUED -> CANCELLED, BUILDING -> DEPLOYING, BUILDING -> FAILED,
 * DEPLOYING -> SUCCESS, DEPLOYING -> FAILED. SUCCESS, FAILED and
 * CANCELLED are terminal. Retrying a failed deployment creates a new
 * deployment record instead of mutating history.</p>
 */
@Entity
@EntityListeners(AuditingEntityListener.class)
@Table(
        name = "deployments",
        indexes = {
                @Index(name = "idx_deployments_organization_id", columnList = "organization_id"),
                @Index(name = "idx_deployments_organization_project_created", columnList = "organization_id, project_id, created_at"),
                @Index(name = "idx_deployments_environment_id", columnList = "environment_id"),
                @Index(name = "idx_deployments_status", columnList = "status")
        }
)
@Getter
@Setter
@NoArgsConstructor
public class Deployment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID deploymentId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "environment_id", nullable = false)
    private UUID environmentId;

    @Column(nullable = false)
    private String branch;

    @Column(name = "commit_sha", length = 64)
    private String commitSha;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DeploymentStatus status = DeploymentStatus.PENDING;

    @CreatedDate
    @Column(name = "created_at", updatable = false, nullable = false)
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @OneToMany(mappedBy = "deployment", cascade = {CascadeType.PERSIST, CascadeType.MERGE}, orphanRemoval = false)
    @OrderBy("stepOrder ASC")
    private List<DeploymentStep> steps = new ArrayList<>();

    @OneToMany(mappedBy = "deployment", cascade = {CascadeType.PERSIST, CascadeType.MERGE}, orphanRemoval = false)
    @OrderBy("timestamp ASC")
    private List<DeploymentLog> logs = new ArrayList<>();

    @Version
    private Long version;

    public void addStep(DeploymentStep step) {
        steps.add(step);
        step.setDeployment(this);
    }

    public void addLog(DeploymentLog log) {
        logs.add(log);
        log.setDeployment(this);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Deployment deployment)) {
            return false;
        }
        return deploymentId != null && deploymentId.equals(deployment.deploymentId);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
