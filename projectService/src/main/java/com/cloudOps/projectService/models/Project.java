package com.cloudOps.projectService.models;

import com.cloudOps.projectService.constant.ProjectStatus;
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
        name = "projects",
        uniqueConstraints = {
                @UniqueConstraint(
                        columnNames = {"organization_id", "slug"}
                )
        }
)
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
public class Project {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID projectId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String slug;

    @Column(length =  1000)
    private String description;


    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;


    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProjectStatus projectStatus = ProjectStatus.ACTIVE;


    @CreatedDate
    @Column(updatable = false, nullable = false)
    private Instant createdAt;


    @LastModifiedDate
    @Column(insertable = false)
    private Instant updatedAt;

    @Version
    private Long version;





}
