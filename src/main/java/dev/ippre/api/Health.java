package dev.ippre.api;

import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
record Health(JdbcClient db) {
    @GetMapping("/health")
    Map<String, String> health() {
        db.sql("select 1").query(Integer.class).single();
        return Map.of("status", "UP");
    }
}
