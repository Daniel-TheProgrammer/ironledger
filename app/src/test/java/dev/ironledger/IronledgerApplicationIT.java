package dev.ironledger;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Starts the whole application against a real PostgreSQL and checks what Phase 0 promises: it runs,
 * it reports its health on the internal port only, and it leaks nothing in error responses.
 */
@Testcontainers
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "management.server.port=0")
class IronledgerApplicationIT {

  @Container
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("ironledger.db.url", POSTGRES::getJdbcUrl);
    registry.add("ironledger.db.username", POSTGRES::getUsername);
    registry.add("ironledger.db.password", POSTGRES::getPassword);
  }

  private final HttpClient http =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

  @Value("${local.server.port}")
  int apiPort;

  @Value("${local.management.port}")
  int managementPort;

  @Test
  void reportsHealthyOnTheManagementPort() throws Exception {
    HttpResponse<String> response = get(managementPort, "/actuator/health");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("\"status\":\"UP\"");
  }

  @Test
  void isReadyOnlyWhenTheDatabaseAnswers() throws Exception {
    HttpResponse<String> response = get(managementPort, "/actuator/health/readiness");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("\"status\":\"UP\"");
  }

  @Test
  void hidesHealthDetails() throws Exception {
    HttpResponse<String> response = get(managementPort, "/actuator/health");

    assertThat(response.body()).doesNotContain("components", "details", "PostgreSQL");
  }

  @Test
  void keepsOperationalEndpointsOffTheApiPort() throws Exception {
    assertThat(apiPort).isNotEqualTo(managementPort);
    assertThat(get(apiPort, "/actuator/health").statusCode()).isEqualTo(404);
  }

  @Test
  void exposesOnlyHealthAndMetrics() throws Exception {
    assertThat(get(managementPort, "/actuator/metrics").statusCode()).isEqualTo(200);
    for (String endpoint : new String[] {"env", "beans", "configprops", "heapdump", "loggers"}) {
      assertThat(get(managementPort, "/actuator/" + endpoint).statusCode())
          .as("actuator endpoint %s", endpoint)
          .isEqualTo(404);
    }
  }

  @Test
  void errorResponsesRevealNoInternals() throws Exception {
    HttpResponse<String> response = get(apiPort, "/no-such-resource");

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(response.body()).doesNotContain("trace", "exception", "springframework");
  }

  private HttpResponse<String> get(int port, String path) throws IOException, InterruptedException {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .timeout(Duration.ofSeconds(10))
            .GET()
            .build();
    return http.send(request, BodyHandlers.ofString());
  }
}
