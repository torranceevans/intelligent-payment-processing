package dev.ippre;

import static dev.ippre.authorization.Reason.*;
import static dev.ippre.hold.State.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.ippre.account.Account;
import dev.ippre.authorization.Purchase;
import dev.ippre.hold.State;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class DomainTest {
    private Purchase dollars(long cents) {
        return new Purchase("fake_alpha", "shop_books", cents, "USD");
    }

    @Test
    void exactPositiveCentsOnly() {
        assertEquals(Long.MAX_VALUE, dollars(Long.MAX_VALUE).cents());
        assertThrows(IllegalArgumentException.class, () -> dollars(0));
        assertThrows(IllegalArgumentException.class, () -> dollars(-1));
        assertThrows(IllegalArgumentException.class, () -> new Purchase("fake_alpha", "shop_books", 1, "EUR"));
        assertThrows(IllegalStateException.class, () -> new Account(1, true, true, 1, 2));
    }

    @Test
    void eligibilityPrecedenceAndExactFunds() {
        assertEquals(ACCOUNT_INACTIVE, eligibility(new Account(1, false, false, 0, 0), dollars(1)));
        assertEquals(INSTRUMENT_DISABLED, eligibility(new Account(1, true, false, 0, 0), dollars(1)));
        var account = new Account(1, true, true, 100000, 30000);
        assertEquals(INSUFFICIENT_FUNDS, eligibility(account, dollars(70001)));
        assertEquals(APPROVED, eligibility(account, dollars(70000)));
    }

    @Test
    void onlyAnOpenHoldCanMoveAndDeadlineIsExclusive() {
        var now = Instant.EPOCH;
        for (State from : State.values()) {
            for (State to : State.values()) {
                assertEquals(from == HELD && (to == REVERSED || to == SETTLED),
                        from.canMoveTo(to, now.plusSeconds(1), now));
                assertEquals(from == HELD && to == EXPIRED, from.canMoveTo(to, now, now));
            }
        }
    }
}
