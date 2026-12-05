package com.cloudOps.deploymentService.dto;

import com.cloudOps.deploymentService.enums.DeploymentStatus;
import com.cloudOps.deploymentService.enums.LogLevel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeploymentPageResponseTest {

    private static final long LARGE_TOTAL = 3_000_000_000L;
    private static final UUID ID = UUID.fromString("3a82ca60-f01d-4b8d-8be7-1c8923ed1a01");
    private static final String TIMESTAMP = "2026-12-05T12:30:00Z";

    @Test
    void deploymentPagePreservesItsContentAndLongTotal() {
        DeploymentResponse deployment = new DeploymentResponse(
                ID, ID, ID, ID, "main", null, "user", DeploymentStatus.PENDING, TIMESTAMP, null, null);
        List<DeploymentResponse> content = new ArrayList<>(List.of(deployment));
        DeploymentPageResponse page = new DeploymentPageResponse(content, 0, 20, LARGE_TOTAL, 150_000_000, true, false);

        content.clear();

        assertThat(page.content()).containsExactly(deployment);
        assertThat(page.totalElements()).isEqualTo(LARGE_TOTAL);
        assertThatThrownBy(() -> page.content().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void logPagePreservesItsContentAndLongTotal() {
        DeploymentLogResponse log = new DeploymentLogResponse(ID, LogLevel.INFO, "Queued", TIMESTAMP);
        List<DeploymentLogResponse> content = new ArrayList<>(List.of(log));
        DeploymentLogPageResponse page = new DeploymentLogPageResponse(content, 0, 50, LARGE_TOTAL, 60_000_000, true, false);

        content.clear();

        assertThat(page.content()).containsExactly(log);
        assertThat(page.totalElements()).isEqualTo(LARGE_TOTAL);
        assertThatThrownBy(() -> page.content().clear()).isInstanceOf(UnsupportedOperationException.class);
    }
}
