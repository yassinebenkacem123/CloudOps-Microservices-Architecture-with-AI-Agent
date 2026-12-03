package com.cloudOps.deploymentService.exception;


import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(value = HttpStatus.BAD_REQUEST)
public class DeploymentAlreadyExistsException extends RuntimeException {
    public DeploymentAlreadyExistsException(String message) {
        super(message);
    }
}
