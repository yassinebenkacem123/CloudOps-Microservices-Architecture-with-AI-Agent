package com.cloudOps.deploymentService.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DeploymentExceptionsTest {

    @Test
    void deploymentNotFoundFormatsMessage() {
        DeploymentNotFoundException ex = new DeploymentNotFoundException("Deployment", "id", "abc");

        assertEquals("Deployment not found with id : 'abc'", ex.getMessage());
    }

    @Test
    void deploymentNotFoundIsAnnotatedWithNotFound() {
        ResponseStatus annotation = DeploymentNotFoundException.class.getAnnotation(ResponseStatus.class);

        assertEquals(HttpStatus.NOT_FOUND, annotation.value());
    }

    @Test
    void deploymentAlreadyExistsKeepsMessage() {
        DeploymentAlreadyExistsException ex = new DeploymentAlreadyExistsException("Deployment already exists");

        assertEquals("Deployment already exists", ex.getMessage());
    }

    @Test
    void deploymentAlreadyExistsIsAnnotatedWithBadRequest() {
        ResponseStatus annotation = DeploymentAlreadyExistsException.class.getAnnotation(ResponseStatus.class);

        assertEquals(HttpStatus.BAD_REQUEST, annotation.value());
    }
}
