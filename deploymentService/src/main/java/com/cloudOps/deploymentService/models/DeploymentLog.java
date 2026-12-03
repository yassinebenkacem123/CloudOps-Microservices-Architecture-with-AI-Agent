package com.cloudOps.deploymentService.models;

import com.cloudOps.deploymentService.enums.LogLevel;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.UUID;

@Entity
@EntityListeners(AuditingEntityListener.class)
@Table(
        name = "deployment_logs",
        indexes = {
                @Index(
                        name = "idx_deployment_logs_deployment_timestamp",
                        columnList = "deployment_id, timestamp"
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeploymentLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID deploymentLogId;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "deployment_id", nullable = false)
    private Deployment deployment;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LogLevel level;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private Instant timestamp;

    public DeploymentLog(LogLevel level, String message) {
        this.level = level;
        this.message = message;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DeploymentLog log)) {
            return false;
        }
        return deploymentLogId != null && deploymentLogId.equals(log.deploymentLogId);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
