package com.cloudOps.deploymentService.services.impl;

import com.cloudOps.deploymentService.dto.DeploymentLogPageResponse;
import com.cloudOps.deploymentService.dto.DeploymentLogResponse;
import com.cloudOps.deploymentService.enums.LogLevel;
import com.cloudOps.deploymentService.exception.DeploymentApiException;
import com.cloudOps.deploymentService.mapper.DeploymentLogMapper;
import com.cloudOps.deploymentService.models.Deployment;
import com.cloudOps.deploymentService.models.DeploymentLog;
import com.cloudOps.deploymentService.repository.DeploymentLogRepo;
import com.cloudOps.deploymentService.repository.DeploymentRepo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeploymentLogServiceImplTest {

    private static final UUID DEPLOYMENT_ID = UUID.randomUUID();
    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID LOG_ID = UUID.randomUUID();
    private static final Instant TIMESTAMP = Instant.parse("2026-12-05T09:00:00Z");

    @Mock
    private DeploymentRepo deployments;
    @Mock
    private DeploymentLogRepo logs;

    private DeploymentLogServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeploymentLogServiceImpl(deployments, logs, new DeploymentLogMapper());
    }

    @Test
    void addsInitialLogToTheAggregateForCascadePersistence() {
        Deployment deployment = new Deployment();

        service.appendInitialLog(deployment, LogLevel.INFO, "Deployment requested");

        assertThat(deployment.getLogs()).singleElement().satisfies(log -> {
            assertThat(log.getDeployment()).isSameAs(deployment);
            assertThat(log.getLevel()).isEqualTo(LogLevel.INFO);
            assertThat(log.getMessage()).isEqualTo("Deployment requested");
        });
        verifyNoInteractions(logs);
    }

    @ParameterizedTest
    @EnumSource(LogLevel.class)
    void persistsAnInternalLogWithItsParentAndMapsItsAuditedTimestamp(LogLevel level) {
        Deployment deployment = new Deployment();
        deployment.setDeploymentId(DEPLOYMENT_ID);
        when(deployments.findById(DEPLOYMENT_ID)).thenReturn(Optional.of(deployment));
        when(logs.save(any(DeploymentLog.class))).thenAnswer(call -> {
            DeploymentLog log = call.getArgument(0);
            assertThat(log.getDeployment()).isSameAs(deployment);
            ReflectionTestUtils.setField(log, "deploymentLogId", LOG_ID);
            ReflectionTestUtils.setField(log, "timestamp", TIMESTAMP);
            return log;
        });

        assertThat(service.appendLog(DEPLOYMENT_ID, level, "Deployment stage reached"))
                .isEqualTo(new DeploymentLogResponse(LOG_ID, level, "Deployment stage reached", TIMESTAMP.toString()));
    }

    @Test
    void rejectsAppendForAMissingParent() {
        assertThatExceptionOfType(DeploymentApiException.class)
                .isThrownBy(() -> service.appendLog(DEPLOYMENT_ID, LogLevel.INFO, "Deployment requested"))
                .satisfies(error -> assertThat(error.code()).isEqualTo("NOT_FOUND"));
        verifyNoInteractions(logs);
    }

    @Test
    void rejectsInvalidMessagesAndLevelsBeforeAccessingTheDatabase() {
        assertThatExceptionOfType(DeploymentApiException.class)
                .isThrownBy(() -> service.appendLog(DEPLOYMENT_ID, LogLevel.INFO, " \t"))
                .satisfies(error -> assertThat(error.code()).isEqualTo("BAD_REQUEST"));
        assertThatExceptionOfType(DeploymentApiException.class)
                .isThrownBy(() -> service.appendLog(DEPLOYMENT_ID, null, "Deployment requested"));
        verifyNoInteractions(deployments, logs);
    }

    @Test
    void rejectsCrossOrganizationReads() {
        assertThatExceptionOfType(DeploymentApiException.class)
                .isThrownBy(() -> service.getLogsByDeploymentId(DEPLOYMENT_ID, ORGANIZATION_ID, null, null))
                .satisfies(error -> assertThat(error.code()).isEqualTo("NOT_FOUND"));
        verifyNoInteractions(logs);
    }

    @Test
    void defaultsToTheFirstPageWithAChronologicalStableSort() {
        PageRequest request = PageRequest.of(0, 50, Sort.by("timestamp", "deploymentLogId"));
        DeploymentLog log = new DeploymentLog(LogLevel.INFO, "Deployment requested");
        ReflectionTestUtils.setField(log, "deploymentLogId", LOG_ID);
        ReflectionTestUtils.setField(log, "timestamp", TIMESTAMP);
        when(deployments.existsByDeploymentIdAndOrganizationId(DEPLOYMENT_ID, ORGANIZATION_ID)).thenReturn(true);
        when(logs.findAllByDeployment_DeploymentId(DEPLOYMENT_ID, request))
                .thenReturn(new PageImpl<>(List.of(log), request, 1));

        DeploymentLogPageResponse page = service.getLogsByDeploymentId(DEPLOYMENT_ID, ORGANIZATION_ID, null, null);

        assertThat(page).isEqualTo(new DeploymentLogPageResponse(List.of(
                new DeploymentLogResponse(LOG_ID, LogLevel.INFO, "Deployment requested", TIMESTAMP.toString())),
                0, 50, 1, 1, false, false));
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,-1", "0,101"})
    void rejectsInvalidPagination(int page, int size) {
        assertThatExceptionOfType(DeploymentApiException.class)
                .isThrownBy(() -> service.getLogsByDeploymentId(DEPLOYMENT_ID, ORGANIZATION_ID, page, size))
                .satisfies(error -> assertThat(error.code()).isEqualTo("BAD_REQUEST"));
        verifyNoInteractions(deployments, logs);
    }
}
