package io.github.noahhhx.mimos.api;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.noahhhx.mimos.api.support.ApiIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MimosApiApplicationTests extends ApiIntegrationTestSupport {

    @LocalServerPort
    int port;

    @LocalManagementPort
    int managementPort;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void contextLoads() {}

    @Test
    void healthIsUpIncludingDatabase() {
        String body = RestClient.builder()
                .baseUrl("http://localhost:" + managementPort)
                .build()
                .get()
                .uri("/actuator/health")
                .retrieve()
                .body(String.class);

        assertThat(body).contains("\"status\":\"UP\"");
        assertThat(body).contains("\"db\"");
    }

    @Test
    void theApiPortAnswersHealthWithoutDetailsForComposeFilesThatProbeIt() {
        String body = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .build()
                .get()
                .uri("/actuator/health")
                .retrieve()
                .body(String.class);

        assertThat(body).contains("\"status\":\"UP\"").doesNotContain("\"db\"").doesNotContain("components");
    }

    @Test
    void metricsAreScrapedFromTheManagementPortOnly() {
        RestClient management = RestClient.builder()
                .baseUrl("http://localhost:" + managementPort)
                .build();
        RestClient api = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .defaultStatusHandler(status -> true, (request, response) -> {})
                .build();
        api.get().uri("/api/v1/public/recipes").retrieve().toBodilessEntity();

        String metrics = management.get().uri("/actuator/prometheus").retrieve().body(String.class);

        assertThat(metrics)
                .contains("jvm_memory_used_bytes")
                .contains("hikaricp_connections")
                .contains("http_server_requests_seconds_count");
        assertThat(api.get()
                        .uri("/actuator/prometheus")
                        .retrieve()
                        .toBodilessEntity()
                        .getStatusCode()
                        .value())
                .isIn(401, 404);
    }

    @Test
    void baselineMigrationApplied() {
        Integer applied =
                jdbc.queryForObject("select count(*) from flyway_schema_history where version = '1'", Integer.class);

        assertThat(applied).isEqualTo(1);
    }
}
