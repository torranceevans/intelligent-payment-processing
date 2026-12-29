package dev.ippre.hold;

import dev.ippre.authorization.Rejected;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public record Holds(JdbcClient db) {
    public record Locked(long account, long cents, State state, Instant deadline) {}

    public void reserve(UUID id, Instant now) {
        db.sql("insert into reservation values (?, ?, 'HELD')")
                .params(id, Timestamp.from(now.plusSeconds(3600))).update();
    }

    public Locked lock(UUID id) {
        // Separate statement after waiting for the account so we see the winner's state.
        db.sql("""
                select a.id from decision d join account a on d.account_id=a.id
                where d.id=? for update of a
                """).param(id).query(Long.class).optional().orElseThrow(() -> new Rejected("UNKNOWN_DECISION"));
        return db.sql("""
                select d.account_id, d.cents, r.state, r.deadline
                from decision d join reservation r on r.decision_id=d.id where d.id=?
                """).param(id).query((row, i) -> new Locked(row.getLong(1), row.getLong(2),
                        State.valueOf(row.getString(3)), row.getTimestamp(4).toInstant()))
                .optional().orElseThrow(() -> new Rejected("INVALID_TRANSITION"));
    }

    public void close(UUID id, Locked hold, State next, Instant now) {
        if (!hold.state().canMoveTo(next, hold.deadline(), now)
                || db.sql("update reservation set state=? where decision_id=? and state='HELD'")
                        .params(next.name(), id).update() != 1) {
            throw new Rejected("INVALID_TRANSITION");
        }
    }
}
