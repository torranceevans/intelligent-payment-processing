package dev.ippre.authorization;

import dev.ippre.account.Accounts;
import dev.ippre.audit.Receipts;
import dev.ippre.hold.Holds;
import dev.ippre.hold.State;
import dev.ippre.ledger.Ledger;
import dev.ippre.risk.Risk;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(timeout = 15)
public class Payments {
    private final Accounts accounts;
    private final Receipts receipts;
    private final Holds holds;
    private final Ledger ledger;
    private final JdbcClient db;
    private final Clock clock;
    private final Risk risk;

    public Payments(Accounts accounts, Receipts receipts, Holds holds, Ledger ledger,
                    JdbcClient db, Clock clock, Risk risk) {
        this.accounts = accounts;
        this.receipts = receipts;
        this.holds = holds;
        this.ledger = ledger;
        this.db = db;
        this.clock = clock;
        this.risk = risk;
    }

    public Outcome authorize(String key, Purchase purchase, UUID correlation) {
        return receipts.once("AUTHORIZE", key, purchase.fingerprint(), correlation,
                () -> decide(purchase));
    }

    private Outcome decide(Purchase purchase) {
        var account = accounts.lock(purchase.token());
        var category = db.sql("select category from merchant where name=?")
                .param(purchase.merchant()).query(String.class).optional()
                .orElseThrow(() -> new Rejected("UNKNOWN_MERCHANT"));
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var id = UUID.randomUUID();
        var reason = Reason.eligibility(account, purchase);
        List<String> findings = reason == Reason.APPROVED
                ? risk.assess(account.id(), purchase.cents(), category, now) : List.of();
        boolean approved = reason == Reason.APPROVED && findings.isEmpty();
        var result = new Outcome(id, approved ? "HELD" : "DECLINED",
                findings.isEmpty() ? reason.name() : findings.getFirst(), risk.policy().version(), findings);
        db.sql("""
                insert into decision(id, account_id, token, merchant, cents, currency,
                                     decided_at, reason, policy, findings)
                values (?,?,?,?,?,?,?,?,?,?)
                """).params(id, account.id(), purchase.token(), purchase.merchant(), purchase.cents(),
                        purchase.currency(), Timestamp.from(now), result.reason(), result.policy(),
                        String.join(",", result.findings())).update();
        if (approved) {
            holds.reserve(id, now);
            accounts.adjust(account.id(), 0, purchase.cents());
        }
        return result;
    }

    public Outcome transition(String key, UUID id, State target, UUID correlation) {
        return receipts.once(target.name(), key, id.toString(), correlation, () -> {
            var hold = holds.lock(id);
            holds.close(id, hold, target, clock.instant());
            boolean settle = target == State.SETTLED;
            accounts.adjust(hold.account(), settle ? -hold.cents() : 0, -hold.cents());
            if (settle) {
                ledger.settle(id, hold);
            }
            return new Outcome(id, target.name(), target.name(), "core-v1", List.of());
        });
    }

    // Internal accounting drill only. No public correction endpoint.
    public Outcome correct(String key, UUID id, UUID correlation) {
        return receipts.once("CORRECT", key, id.toString(), correlation, () -> {
            var hold = holds.lock(id);
            ledger.compensate(id, hold);
            accounts.adjust(hold.account(), hold.cents(), 0);
            return new Outcome(id, "CORRECTED", "CORRECTED", "core-v1", List.of());
        });
    }
}
