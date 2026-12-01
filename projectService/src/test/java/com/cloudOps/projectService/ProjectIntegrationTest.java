package com.cloudOps.projectService;

import com.cloudOps.projectService.dto.ProjectDTO;
import com.cloudOps.projectService.repository.ProjectRepo;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProjectRepo projectRepo;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        projectRepo.deleteAll();
    }

    @Test
    void shouldCreateProjectSuccessfully() throws Exception {
        UUID orgId = UUID.randomUUID();
        ProjectDTO request = new ProjectDTO();
        request.setName("Integration Project");
        request.setSlug("int-project");
        request.setOrganizationId(orgId);
        request.setDescription("Integration Test Description");

        mockMvc.perform(post("/api/v1/project/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Integration Project"))
                .andExpect(jsonPath("$.slug").value("int-project"))
                .andExpect(jsonPath("$.organizationId").value(orgId.toString()))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
    }

    @Test
    void shouldReturnConflictWhenProjectAlreadyExists() throws Exception {
        UUID orgId = UUID.randomUUID();
        ProjectDTO request = new ProjectDTO();
        request.setName("Existing Project");
        request.setSlug("existing-project");
        request.setOrganizationId(orgId);

        // First creation
        mockMvc.perform(post("/api/v1/project/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        // Second creation with same slug and orgId
        mockMvc.perform(post("/api/v1/project/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldGetProjectsByOrganization() throws Exception {
        UUID orgId = UUID.randomUUID();
        
        ProjectDTO p1 = new ProjectDTO();
        p1.setName("Project 1");
        p1.setSlug("p1");
        p1.setOrganizationId(orgId);

        ProjectDTO p2 = new ProjectDTO();
        p2.setName("Project 2");
        p2.setSlug("p2");
        p2.setOrganizationId(orgId);

        mockMvc.perform(post("/api/v1/project/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(p1)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/project/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(p2)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/project/getAll")
                        .param("organizationId", orgId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size()").value(2))
                .andExpect(jsonPath("$[0].organizationId").value(orgId.toString()))
                .andExpect(jsonPath("$[1].organizationId").value(orgId.toString()));
    }

    @Test
    void shouldArchiveProject() throws Exception {
        UUID orgId = UUID.randomUUID();
        ProjectDTO request = new ProjectDTO();
        request.setName("To Archive");
        request.setSlug("archive-me");
        request.setOrganizationId(orgId);

        String responseJson = mockMvc.perform(post("/api/v1/project/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        UUID projectId = UUID.fromString(objectMapper.readTree(responseJson).get("projectId").asText());

        mockMvc.perform(delete("/api/v1/project/" + projectId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/project/" + projectId)
                        .header("X-Organization-Id", orgId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
    }

    @Test
    void shouldReturnNotFoundWhenGettingProjectWithWrongOrganization() throws Exception {
        UUID orgId1 = UUID.randomUUID();
        UUID orgId2 = UUID.randomUUID();

        ProjectDTO request = new ProjectDTO();
        request.setName("Org 1 Project");
        request.setSlug("org1-project");
        request.setOrganizationId(orgId1);

        String responseJson = mockMvc.perform(post("/api/v1/project/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        UUID projectId = UUID.fromString(objectMapper.readTree(responseJson).get("projectId").asText());

        // Attempt to get project with wrong organization ID
        mockMvc.perform(get("/api/v1/project/" + projectId)
                        .header("X-Organization-Id", orgId2.toString()))
                .andExpect(status().isNotFound());

        // Successfully get project with correct organization ID
        mockMvc.perform(get("/api/v1/project/" + projectId)
                        .header("X-Organization-Id", orgId1.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId").value(projectId.toString()));
    }

    @Test
    void shouldUpdateProjectSuccessfully() throws Exception {
        UUID orgId = UUID.randomUUID();
        ProjectDTO createRequest = new ProjectDTO();
        createRequest.setName("Initial Project");
        createRequest.setSlug("initial-project");
        createRequest.setOrganizationId(orgId);

        String responseJson = mockMvc.perform(post("/api/v1/project/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        UUID projectId = UUID.fromString(objectMapper.readTree(responseJson).get("projectId").asText());

        ProjectDTO updateRequest = new ProjectDTO();
        updateRequest.setName("Updated Name");
        updateRequest.setSlug("updated-slug");
        updateRequest.setOrganizationId(orgId);

        mockMvc.perform(put("/api/v1/project/update/" + projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated Name"))
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());
    }
}
