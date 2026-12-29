package dev.ippre.risk;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
@EnableConfigurationProperties(Policy.class)
public record Risk(Policy policy, JdbcClient db) {
    public List<String> assess(long account, long cents, String category, Instant now) {
        // Call after the account lock. Include earlier commits at the very same clock tick.
        return db.sql("""
                select count(*) filter (where reason='APPROVED') as approvals,
                       count(*) filter (where reason not in ('APPROVED','REPEATED_DECLINES')) as declines,
                       count(*) filter (where decided_at>?) as future
                from decision where account_id=? and decided_at>?
                """).params(Timestamp.from(now), account, Timestamp.from(now.minusSeconds(policy.windowSeconds())))
                .query((row, i) -> {
                    if (row.getLong("future") > 0) {
                        throw new IllegalStateException("Nonmonotonic account time");
                    }
                    return policy.evaluate(cents, category, row.getLong("approvals"), row.getLong("declines"));
                }).single();
    }
}
