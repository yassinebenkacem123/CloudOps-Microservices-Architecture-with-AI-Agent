package com.cloudOps.deploymentService.client;

import com.cloudOps.deploymentService.exception.DeploymentApiException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(classes = ProjectServiceClientHttpTest.TestConfig.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class ProjectServiceClientHttpTest {

    private static final UUID PROJECT_ID = UUID.fromString("4b8554f0-b5ef-41b1-9134-60021034096a");
    private static final UUID ENVIRONMENT_ID = UUID.fromString("8bdae095-2c24-4724-8953-fdb82d401b5e");
    private static final UUID ORGANIZATION_ID = UUID.fromString("78c708b1-f4c0-44ab-b83f-4d5af5d03e53");
    private static final UUID REPOSITORY_ID = UUID.fromString("0392ce1c-eb77-42fd-a677-877047404a33");
    private static final String PROJECT_PATH = "/api/v1/project/" + PROJECT_ID;
    private static final String ENVIRONMENT_PATH = "/api/v1/projects/" + PROJECT_ID + "/environments/" + ENVIRONMENT_ID;
    private static final String REPOSITORY_PATH = "/api/v1/projects/" + PROJECT_ID + "/repository";

    private static final Queue<Request> requests = new ConcurrentLinkedQueue<>();
    private static final ConcurrentHashMap<String, Responder> responses = new ConcurrentHashMap<>();
    private static final HttpServer server = startServer();

    @Autowired
    private ProjectDeploymentValidator validator;

    @DynamicPropertySource
    static void configureFeign(DynamicPropertyRegistry registry) {
        String prefix = "spring.cloud.openfeign.client.config.PROJECTSERVICE.";
        registry.add(prefix + "url", () -> "http://127.0.0.1:" + server.getAddress().getPort());
        registry.add(prefix + "connectTimeout", () -> 1000);
        registry.add(prefix + "readTimeout", () -> 1000);
    }

    @BeforeEach
    void stubProjectResources() {
        requests.clear();
        responses.clear();
        reply(PROJECT_PATH, 200, """
                {"projectId":"%s","organizationId":"%s","status":"ACTIVE","name":"example"}
                """.formatted(PROJECT_ID, ORGANIZATION_ID));
        reply(ENVIRONMENT_PATH, 200, """
                {"environmentId":"%s","type":"DEVELOPMENT","branch":"main","autoDeploy":false}
                """.formatted(ENVIRONMENT_ID));
        reply(REPOSITORY_PATH, 200, """
                {"sourceRepositoryId":"%s","repositoryUrl":"https://github.com/example/fixture","gitProvider":"GITHUB",
                  "defaultBranch":"main","rootDirectory":"/"}
                """.formatted(REPOSITORY_ID));
    }

    @AfterAll
    static void stopServer() {
        server.stop(0);
    }

    @Test
    void validatesActualPathsScopedHeaderAndResponseDtos() {
        validator.validate(PROJECT_ID, ENVIRONMENT_ID, ORGANIZATION_ID);

        assertThat(requests).containsExactly(
                new Request("GET", PROJECT_PATH, ORGANIZATION_ID.toString()),
                new Request("GET", ENVIRONMENT_PATH, null),
                new Request("GET", REPOSITORY_PATH, null));
    }

    @Test
    void reportsProjectNotFoundAndStopsBeforeChildRequests() {
        reply(PROJECT_PATH, 404, "{}");

        assertValidationError("NOT_FOUND", "Project not found");
        assertThat(requests).containsExactly(new Request("GET", PROJECT_PATH, ORGANIZATION_ID.toString()));
    }

    @Test
    void distinguishesLegacyMissingEnvironmentResponseFromOtherServerErrors() {
        reply(ENVIRONMENT_PATH, 500, """
                {"status":"INTERNAL_SERVER_ERROR","errorMessage":"Environment not found with id %s for project %s"}
                """.formatted(ENVIRONMENT_ID, PROJECT_ID));

        assertValidationError("NOT_FOUND", "Environment not found");
        assertThat(requests).extracting(Request::path).containsExactly(PROJECT_PATH, ENVIRONMENT_PATH);
    }

    @Test
    void distinguishesLegacyMissingRepositoryResponseFromOtherServerErrors() {
        reply(REPOSITORY_PATH, 500, """
                {"status":"INTERNAL_SERVER_ERROR","errorMessage":"Source repository not found for project %s"}
                """.formatted(PROJECT_ID));

        assertValidationError("NOT_FOUND", "Source repository not configured");
    }

    @Test
    void mapsAnUnrelatedHttpFailureWithoutExposingItsPayload() {
        reply(ENVIRONMENT_PATH, 500, """
                {"errorMessage":"Internal database failure at https://private.invalid"}
                """);

        assertValidationError("DOWNSTREAM_SERVICE_UNAVAILABLE", "Project Service request failed");
    }

    @Test
    void mapsAnInvalidSuccessPayloadToControlledFailure() {
        reply(PROJECT_PATH, 200, """
                {"projectId":"invalid-uuid","organizationId":"%s","status":"ACTIVE"}
                """.formatted(ORGANIZATION_ID));

        assertValidationError("DOWNSTREAM_SERVICE_UNAVAILABLE", "Project Service request failed");
    }

    @Test
    void mapsAReadTimeoutWhenTheServerDoesNotRespond() {
        CountDownLatch release = new CountDownLatch(1);
        responses.put(PROJECT_PATH, exchange -> {
            try {
                release.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });

        try {
            assertValidationError("DOWNSTREAM_SERVICE_UNAVAILABLE", "Project Service request failed");
        } finally {
            release.countDown();
        }
    }

    @Test
    void mapsADroppedConnectionToControlledFailure() {
        responses.put(PROJECT_PATH, HttpExchange::close);

        assertValidationError("DOWNSTREAM_SERVICE_UNAVAILABLE", "Project Service request failed");
    }

    private void assertValidationError(String code, String message) {
        assertThatThrownBy(() -> validator.validate(PROJECT_ID, ENVIRONMENT_ID, ORGANIZATION_ID))
                .isInstanceOfSatisfying(DeploymentApiException.class, error -> {
                    assertThat(error.code()).isEqualTo(code);
                    assertThat(error.getMessage()).isEqualTo(message);
                });
    }

    private static void reply(String path, int status, String json) {
        responses.put(path, exchange -> {
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        });
    }

    private static HttpServer startServer() {
        try {
            HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            httpServer.createContext("/", exchange -> {
                try (exchange) {
                    String path = exchange.getRequestURI().getPath();
                    requests.add(new Request(exchange.getRequestMethod(), path,
                            exchange.getRequestHeaders().getFirst("X-Organization-Id")));
                    Responder responder = responses.get(path);
                    if (responder == null) {
                        exchange.sendResponseHeaders(404, -1);
                    } else {
                        responder.respond(exchange);
                    }
                }
            });
            httpServer.start();
            return httpServer;
        } catch (IOException failure) {
            throw new IllegalStateException("Could not start the Project Service HTTP test stub", failure);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableFeignClients(clients = ProjectServiceClient.class)
    @Import(ProjectDeploymentValidator.class)
    @ImportAutoConfiguration({FeignAutoConfiguration.class, JacksonAutoConfiguration.class})
    static class TestConfig {
    }

    private record Request(String method, String path, String organizationId) {
    }

    @FunctionalInterface
    private interface Responder {
        void respond(HttpExchange exchange) throws IOException;
    }
}
