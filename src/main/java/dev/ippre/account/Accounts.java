package dev.ippre.account;

import dev.ippre.authorization.Rejected;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public record Accounts(JdbcClient db) {
    public record Balance(long posted, long held, long available) {}

    private static final String LOOKUP = """
            select a.id, a.active, i.enabled, a.posted, a.held
            from instrument i join account a on i.account_id=a.id where i.token=?
            """;

    public Account lock(String token) {
        return db.sql(LOOKUP + " for update of a,i").param(token)
                .query(Account.class).optional().orElseThrow(() -> new Rejected("UNKNOWN_TOKEN"));
    }

    public Balance balance(String token) {
        var account = db.sql(LOOKUP).param(token).query(Account.class).optional()
                .orElseThrow(() -> new Rejected("UNKNOWN_TOKEN"));
        return new Balance(account.posted(), account.held(), account.available());
    }

    public void adjust(long id, long postedDelta, long heldDelta) {
        if (db.sql("update account set posted=posted+?, held=held+? where id=?")
                .params(postedDelta, heldDelta, id).update() != 1) {
            throw new IllegalStateException("Missing account");
        }
    }
}
