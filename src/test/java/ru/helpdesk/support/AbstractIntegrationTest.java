package ru.helpdesk.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Основа интеграционных и сквозных тестов: полный контекст приложения, настоящий PostgreSQL
 * (Testcontainers), миграции Flyway и управляемое время. Контейнер запускается один раз на весь прогон
 * (его останавливает Ryuk), а перед каждым тестом данные очищаются - порядок тестов не важен.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestClockConfig.class)
@Tag("integration")
public abstract class AbstractIntegrationTest {

    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17"));

    private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected ObjectMapper objectMapper;

    @LocalServerPort
    protected int port;

    @BeforeEach
    void resetState() {
        jdbcTemplate.execute("TRUNCATE TABLE ticket_status_history, tickets RESTART IDENTITY");
        clock.set(TestClockConfig.START);
    }

    protected long defaultCategoryId() {
        Long id = jdbcTemplate.queryForObject("SELECT min(id) FROM categories", Long.class);
        return id == null ? 0 : id;
    }

    protected long categoryId(String name) {
        Long id = jdbcTemplate.queryForObject("SELECT id FROM categories WHERE name = ?", Long.class, name);
        return id == null ? 0 : id;
    }

    // --- MockMvc-помощники ---

    protected ResultActions getJson(String url) throws Exception {
        return mockMvc.perform(get(url).accept(MediaType.APPLICATION_JSON));
    }

    protected ResultActions postJson(String url, Object body) throws Exception {
        return postRaw(url, objectMapper.writeValueAsString(body));
    }

    protected ResultActions postRaw(String url, String json) throws Exception {
        return mockMvc.perform(withBody(post(url), json));
    }

    protected ResultActions patchJson(String url, Object body) throws Exception {
        return patchRaw(url, objectMapper.writeValueAsString(body));
    }

    protected ResultActions patchRaw(String url, String json) throws Exception {
        return mockMvc.perform(withBody(patch(url), json));
    }

    private static MockHttpServletRequestBuilder withBody(MockHttpServletRequestBuilder builder, String json) {
        return builder.contentType(MediaType.APPLICATION_JSON)
                .characterEncoding("UTF-8")
                .accept(MediaType.APPLICATION_JSON)
                .content(json);
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    protected long createTicket(String title, long categoryId, String priority, Instant dueAt) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("categoryId", categoryId);
        if (priority != null) {
            body.put("priority", priority);
        }
        if (dueAt != null) {
            body.put("dueAt", dueAt.toString());
        }
        MvcResult result = postJson("/api/tickets", body).andExpect(status().isCreated()).andReturn();
        return json(result).get("id").asLong();
    }

    protected long createTicket(String title) throws Exception {
        return createTicket(title, defaultCategoryId(), null, null);
    }

    protected void changeStatus(long ticketId, String newStatus) throws Exception {
        patchJson("/api/tickets/" + ticketId + "/status", Map.of("status", newStatus)).andExpect(status().isOk());
    }

    // --- настоящий HTTP (для сквозных тестов) ---

    protected HttpResponse<String> http(String method, String path, String jsonBody) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept", "application/json");
        if (jsonBody == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        }
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    protected JsonNode body(HttpResponse<String> response) throws Exception {
        return objectMapper.readTree(response.body());
    }
}
