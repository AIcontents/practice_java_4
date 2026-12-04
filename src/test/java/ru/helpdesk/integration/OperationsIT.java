package ru.helpdesk.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.helpdesk.support.AbstractIntegrationTest;

/** Эксплуатационные проверки: health check и OpenAPI-документ (по настоящему HTTP). */
class OperationsIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("GET /actuator/health: приложение и база данных доступны (UP)")
    void healthCheckReportsUp() throws Exception {
        HttpResponse<String> response = http("GET", "/actuator/health", null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(body(response).get("status").asText()).isEqualTo("UP");
    }

    @Test
    @DisplayName("GET /actuator/health/readiness: проба готовности включает проверку БД")
    void readinessProbeIsUp() throws Exception {
        HttpResponse<String> response = http("GET", "/actuator/health/readiness", null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(body(response).get("status").asText()).isEqualTo("UP");
    }

    @Test
    @DisplayName("GET /v3/api-docs: OpenAPI описывает методы заявок, категорий и отчёта")
    void openApiDocumentDescribesTheApi() throws Exception {
        HttpResponse<String> response = http("GET", "/v3/api-docs", null);

        assertThat(response.statusCode()).isEqualTo(200);
        var paths = body(response).get("paths");
        assertThat(paths.has("/api/tickets")).isTrue();
        assertThat(paths.has("/api/tickets/{id}")).isTrue();
        assertThat(paths.has("/api/tickets/{id}/status")).isTrue();
        assertThat(paths.has("/api/tickets/{id}/history")).isTrue();
        assertThat(paths.has("/api/categories")).isTrue();
        assertThat(paths.has("/api/reports/summary")).isTrue();
    }

    @Test
    @DisplayName("GET /swagger-ui.html: интерфейс Swagger UI доступен")
    void swaggerUiIsAvailable() throws Exception {
        HttpResponse<String> response = http("GET", "/swagger-ui/index.html", null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).containsIgnoringCase("swagger");
    }
}
