package com.cloudOps.deploymentService.models;

import com.cloudOps.deploymentService.enums.DeploymentStepStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "deployment_steps",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_deployment_steps_deployment_order",
                        columnNames = {"deployment_id", "step_order"}
                )
        }
)
@Check(constraints = "step_order > 0")
@Getter
@Setter
@NoArgsConstructor
public class DeploymentStep {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID deploymentStepId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "deployment_id", nullable = false)
    private Deployment deployment;

    @Column(nullable = false)
    private String name;

    @Column(name = "step_order", nullable = false)
    private Integer stepOrder;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DeploymentStepStatus status = DeploymentStepStatus.PENDING;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DeploymentStep step)) {
            return false;
        }
        return deploymentStepId != null && deploymentStepId.equals(step.deploymentStepId);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
