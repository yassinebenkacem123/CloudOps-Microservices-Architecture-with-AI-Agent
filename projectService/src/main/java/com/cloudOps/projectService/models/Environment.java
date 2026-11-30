package com.cloudOps.projectService.models;

import com.cloudOps.projectService.constant.EnvironmentType;
import com.cloudOps.projectService.constant.GitProvider;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.UUID;

@Entity
@EntityListeners(AuditingEntityListener.class)
@Table(
        name = "environments",
        uniqueConstraints = {
                @UniqueConstraint(
                        columnNames = {"project_id", "name"}
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Environment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID environmentId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EnvironmentType type;

    private String branch;

    private boolean autoDeploy = false;


    @CreatedDate
    @Column(updatable = false, nullable = false)
    private Instant createdAt;


    @LastModifiedDate
    @Column(insertable = false)
    private Instant updatedAt;


}
