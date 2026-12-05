package com.cloudOps.deploymentService.services;

@FunctionalInterface
public interface DeploymentIdentityProvider {

    String currentActor();
}
