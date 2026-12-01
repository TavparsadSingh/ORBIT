package com.orbit.backend;

import com.orbit.backend.auth.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies the API route prefix and credential rotation under the production profiles. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:postgres-profile-route;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.flyway.enabled=false",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "management.endpoints.enabled-by-default=false"
        })
@ActiveProfiles({"postgres", "k8s"})
class PostgresProfileRouteTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Test
    void healthLoginAndCredentialRotationUseTheSingleApiPrefix() {
        ResponseEntity<Map> health = rest.getForEntity(url("/api/v1/health"), Map.class);
        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).containsEntry("status", "UP");

        ResponseEntity<Map> login = post("/api/v1/auth/login",
                Map.of("username", "operator", "password", "orbit"), null);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String token = (String) login.getBody().get("token");
        assertThat(token).isNotBlank();

        ResponseEntity<Map> rotation = post("/api/v1/auth/change-credentials",
                Map.of("currentPassword", "orbit", "newUsername", "phase1-route-check",
                        "newPassword", "phase1-route-check-password"), token);
        assertThat(rotation.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Map<?, ?>) rotation.getBody().get("session")).get("mustChangeCredentials"))
                .isEqualTo(false);
    }

    private ResponseEntity<Map> post(String path, Map<String, String> payload, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.add(HttpHeaders.COOKIE, JwtService.COOKIE_NAME + "=" + token);
        return rest.exchange(url(path), HttpMethod.POST,
                new HttpEntity<>(payload, headers), Map.class);
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }
}
