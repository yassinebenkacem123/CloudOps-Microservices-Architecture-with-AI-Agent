package com.cloudOps.projectService;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

@SpringBootApplication
public class ProjectServiceApplication {
 // starting the app
	public static void main(String[] args) {
		SpringApplication.run(ProjectServiceApplication.class, args);
	}


}
