package dev.ippre.audit;

import dev.ippre.authorization.Outcome;
import dev.ippre.authorization.Rejected;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Component
public class Receipts {
    private final JdbcTemplate sql;
    private final ObjectMapper json;

    public Receipts(JdbcTemplate sql, ObjectMapper json) {
        this.sql = sql;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome once(String operation, String key, String fingerprint, UUID correlation,
                        Supplier<Outcome> action) {
        if (key == null || !key.matches("req_[a-z]{1,48}")) {
            throw new IllegalArgumentException("INVALID_KEY");
        }
        // Serialize first use across instances. Collisions only cause additional waiting.
        sql.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))",
                (row, i) -> true, operation + ":" + key);
        var prior = sql.query("""
                select fingerprint, outcome from receipt where operation=? and request_key=?
                """, (row, i) -> {
                    if (!fingerprint.equals(row.getString(1))) {
                        throw new Rejected("KEY_CONFLICT");
                    }
                    return json.readValue(row.getString(2), Outcome.class);
                }, operation, key);
        if (!prior.isEmpty()) {
            return prior.getFirst();
        }
        Outcome result = action.get();
        sql.update("""
                insert into receipt(operation, request_key, fingerprint, decision_id, correlation, outcome)
                values (?, ?, ?, ?, ?, ?)
                """, operation, key, fingerprint, result.id(), correlation, json.writeValueAsString(result));
        return result;
    }
}
