package dev.ippre;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.databind.json.JsonMapper;

@Import(PaymentsIT.Time.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HealthIT {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void health() throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/health"))
                .timeout(Duration.ofSeconds(10)).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertEquals("{\"status\":\"UP\"}", response.body());
    }

    private static final String BODY = """
            {"token":"fake_alpha","merchant":"shop_books","cents":30000,"currency":"USD"}
            """;

    private String post(String path, String key, String body, int status) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v1/authorizations" + path))
                .header("Content-Type", "application/json").timeout(Duration.ofSeconds(10));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        var response = client.send(request.POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), response.body());
        UUID.fromString(response.headers().firstValue("X-Correlation-ID").orElseThrow());
        var yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        Object document = yaml.load(Files.readString(Path.of("docs/openapi.yaml")));
        var mapper = JsonMapper.builder().build();
        var contract = mapper.valueToTree(document);
        var endpoint = "/v1/authorizations" + (path.isEmpty() ? "" : "/{id}/{action}");
        var codes = contract.path("paths").path(endpoint).path("post").path("responses");
        assertTrue(codes.has(Integer.toString(status)), "Undocumented HTTP status");
        var schema = contract.path("components").path("responses").path(status == 200 ? "Outcome" : "Error")
                .path("content").path("application/json").path("schema");
        Set<String> required = new HashSet<>();
        schema.path("required").forEach(field -> required.add(field.asString()));
        var actual = mapper.readTree(response.body());
        assertEquals(required, new HashSet<>(actual.propertyNames()));
        String field = status == 200 ? "state" : "reason";
        var values = schema.path("properties").path(field).path("enum");
        assertTrue(values.valueStream().anyMatch(actual.path(field)::equals));
        return response.body();
    }

    @Test
    void strictContract() throws Exception {
        for (var value : new String[]{"0", "-1", "1.0", "1e2", "\"1\"", "null", "true", "1,\"cents\":2"}) {
            post("", "req_bad", BODY.replace("30000", value), 400);
        }
        post("", null, BODY, 400);
        post("", "req_invalid1", BODY, 400);
        post("", "req_bad", "{", 400);
        post("", "req_bad", "", 400);
        post("", "req_bad", BODY + "{}", 400);
        post("", "req_bad", BODY.replace("USD", "EUR"), 400);
        post("", "req_bad", BODY.replace("fake_alpha", "real"), 400);
        post("", "req_bad", BODY.replace("}", ",\"cvv\":\"forbidden\"}"), 400);
        post("", "req_bad", "x".repeat(1025), 413);
        post("", "req_bad", BODY.replace("alpha", "missing"), 404);
        post("", "req_bad", BODY.replace("books", "missing"), 404);
    }

    @Test
    void approvalReplayAndSettle() throws Exception {
        var approval = post("", "req_api", BODY, 200);
        assertEquals(approval, post("", "req_api", BODY.strip(), 200));
        post("", "req_api", BODY.replace("30000", "10"), 409);
        var json = JsonMapper.builder().build().readTree(approval);
        assertEquals("HELD", json.path("state").asString());
        var base = "/" + json.path("id").asString();
        post(base + "/settle", "req_api", BODY, 400);
        var settled = post(base + "/settle", "req_api", "", 200);
        assertEquals(settled, post(base + "/settle", "req_api", "", 200));
        post(base + "/reverse", "req_api", "", 409);
    }

    @Test
    void statusAndRiskDeclines() throws Exception {
        var mapper = JsonMapper.builder().build();
        for (var pair : new String[][]{{"blocked", "INSTRUMENT_DISABLED"}, {"inactive", "ACCOUNT_INACTIVE"}}) {
            var result = post("", "req_" + pair[0], BODY.replace("alpha", pair[0]), 200);
            assertEquals(pair[1], mapper.readTree(result).path("reason").asString());
        }
        String payload = BODY.replace("alpha", "beta").replace("books", "arcade");
        String declined = post("", "req_arcade", payload, 200);
        var json = mapper.readTree(declined);
        assertEquals("CATEGORY_BLOCKED", json.path("reason").asString());
        assertEquals("DECLINED", json.path("state").asString());
        assertEquals(declined, post("", "req_arcade", payload, 200));
    }

    @Test
    void storageFailureIsSanitizedAndRetryable() throws Exception {
        db.execute("alter table receipt add constraint inject_failure check (request_key <> 'req_error') not valid");
        try {
            assertEquals("{\"reason\":\"PROCESSING_ERROR\"}", post("", "req_error", BODY, 503));
            assertEquals(0, db.queryForObject("select count(*) from receipt where request_key='req_error'", Integer.class));
        } finally {
            db.execute("alter table receipt drop constraint inject_failure");
        }
        String retry = post("", "req_error", BODY, 200);
        assertEquals("HELD", JsonMapper.builder().build().readTree(retry).path("state").asString());
    }
}
