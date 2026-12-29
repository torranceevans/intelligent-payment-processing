package dev.ippre.ledger;

import dev.ippre.authorization.Rejected;
import dev.ippre.hold.Holds.Locked;
import dev.ippre.hold.State;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public record Ledger(JdbcClient db) {
    public record Issue(long account, String discrepancy, UUID decision) {}

    public void settle(UUID id, Locked hold) {
        db.sql("insert into journal(account_id, decision_id, kind, cents) values (?,?,'SETTLEMENT',?)")
                .params(hold.account(), id, hold.cents()).update();
    }

    public void compensate(UUID id, Locked hold) {
        if (hold.state() != State.SETTLED || db.sql("""
                insert into journal(account_id, decision_id, kind, cents)
                select account_id, decision_id, 'CORRECTION', cents
                from journal where decision_id=? and kind='SETTLEMENT'
                on conflict do nothing
                """).param(id).update() != 1) {
            throw new Rejected("INVALID_CORRECTION");
        }
    }

    public List<Issue> reconcile() {
        return db.sql("select * from discrepancies order by account, discrepancy, decision")
                .query(Issue.class).list();
    }
}
