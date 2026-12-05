package com.cloudOps.deploymentService.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TriggerDeploymentInputTest {

    private static final UUID PROJECT_ID = UUID.fromString("3a82ca60-f01d-4b8d-8be7-1c8923ed1a01");
    private static final UUID ENVIRONMENT_ID = UUID.fromString("3a82ca60-f01d-4b8d-8be7-1c8923ed1a02");

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidatorFactory() {
        validatorFactory.close();
    }

    @Test
    void rejectsMissingProjectId() {
        assertViolation(new TriggerDeploymentInput(null, ENVIRONMENT_ID, "main"), "projectId");
    }

    @Test
    void rejectsMissingEnvironmentId() {
        assertViolation(new TriggerDeploymentInput(PROJECT_ID, null, "main"), "environmentId");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t\n"})
    void rejectsBlankBranch(String branch) {
        assertViolation(new TriggerDeploymentInput(PROJECT_ID, ENVIRONMENT_ID, branch), "branch");
    }

    @Test
    void rejectsBranchLongerThan255Characters() {
        assertViolation(new TriggerDeploymentInput(PROJECT_ID, ENVIRONMENT_ID, "a".repeat(256)), "branch");
    }

    @Test
    void acceptsValidInputAtMaximumBranchLength() {
        assertThat(validator.validate(new TriggerDeploymentInput(PROJECT_ID, ENVIRONMENT_ID, "a".repeat(255))))
                .isEmpty();
    }

    private void assertViolation(TriggerDeploymentInput input, String field) {
        assertThat(validator.validate(input))
                .extracting(ConstraintViolation::getPropertyPath)
                .extracting(Object::toString)
                .containsExactly(field);
    }
}
