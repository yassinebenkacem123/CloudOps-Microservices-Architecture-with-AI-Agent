package com.cloudOps.deploymentService.services.impl;

import com.cloudOps.deploymentService.exception.DeploymentApiException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

final class Pagination {

    private Pagination() {
    }

    static PageRequest page(Integer page, Integer size, int defaultSize, Sort sort) {
        int pageNumber = page == null ? 0 : page;
        int pageSize = size == null ? defaultSize : size;
        if (pageNumber < 0) {
            throw DeploymentApiException.badRequest("Page must be zero or greater.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw DeploymentApiException.badRequest("Page size must be between 1 and 100.");
        }
        return PageRequest.of(pageNumber, pageSize, sort);
    }
}
