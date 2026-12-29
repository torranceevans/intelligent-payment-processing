package dev.ippre;

import static dev.ippre.hold.State.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.ippre.account.Accounts;
import dev.ippre.account.Accounts.Balance;
import dev.ippre.authorization.*;
import dev.ippre.ledger.Ledger;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Timeout(45)
class PaymentsIT {
    static class TestClock extends Clock {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        public Instant instant() { return now; }
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
    }

    @TestConfiguration
    static class Time {
        @Bean @Primary
        TestClock controlledTime() { return new TestClock(); }
    }

    @Autowired TestClock clock;
    @Autowired JdbcTemplate db;
    @Autowired Payments service;
    @Autowired Accounts accounts;
    @Autowired Ledger ledger;
    private static final AtomicLong IDS = new AtomicLong(10);
    private final long account = IDS.incrementAndGet();
    private final String token = "fake_" + letters();
    private final UUID trace = UUID.randomUUID();

    private static String letters() {
        return UUID.randomUUID().toString().replace("-", "").replaceAll("[0-9]", "g");
    }

    private String key() { return "req_" + letters(); }
    private Purchase buy(long cents) { return new Purchase(token, "shop_books", cents, "USD"); }
    private Outcome authorize(long cents) { return service.authorize(key(), buy(cents), trace); }
    private int count(String sql, Object... args) { return db.queryForObject(sql, Integer.class, args); }

    @BeforeEach
    void open() {
        db.update("insert into account values (?,true,100000,0)", account);
        db.update("insert into instrument values (?,?,true)", token, account);
        db.update("insert into journal(account_id,kind,cents) values (?,'OPENING',100000)", account);
    }

    @AfterEach
    void check() {
        assertEquals(List.of(), ledger.reconcile());
    }

    @Test
    void replayConflictAndRelease() {
        String key = key();
        var outcome = service.authorize(key, buy(30000), trace);
        assertEquals("HELD", outcome.state());
        assertEquals(new Balance(100000, 30000, 70000), accounts.balance(token));
        assertEquals(outcome, service.authorize(key, buy(30000), UUID.randomUUID()));
        assertEquals("KEY_CONFLICT", assertThrows(Rejected.class,
                () -> service.authorize(key, buy(30001), trace)).getMessage());
        var declined = authorize(70001);
        assertEquals("INSUFFICIENT_FUNDS", declined.reason());
        assertThrows(Rejected.class, () -> service.transition(key(), declined.id(), SETTLED, trace));
        var result = service.transition(key, outcome.id(), REVERSED, trace);
        assertEquals(result, service.transition(key, outcome.id(), REVERSED, trace));
        assertThrows(Rejected.class, () -> service.transition(key(), outcome.id(), REVERSED, trace));
        assertThrows(Rejected.class, () -> service.transition(key, declined.id(), REVERSED, trace));
        assertEquals(new Balance(100000, 0, 100000), accounts.balance(token));
        assertEquals(outcome, service.authorize(key, buy(30000), trace));
        assertEquals(3, count("select count(*) from receipt where correlation=?", trace));
    }

    @Test
    void journalAndCompensation() {
        var id = authorize(30000).id();
        String key = key();
        var result = service.transition(key, id, SETTLED, trace);
        assertEquals(result, service.transition(key, id, SETTLED, trace));
        assertThrows(Rejected.class, () -> service.transition(key(), id, SETTLED, trace));
        assertEquals(new Balance(70000, 0, 70000), accounts.balance(token));
        assertEquals(1, count("""
                select count(*) from journal where decision_id=? and cents=30000 and currency='USD'
                and debit='CUSTOMER' and credit='CLEARING'
                """, id));
        assertThrows(DataAccessException.class, () -> db.update("""
                insert into journal(account_id,kind,cents,decision_id) values (?,'SETTLEMENT',30000,?)
                """, account, id));
        assertThrows(DataAccessException.class, () -> db.update("delete from journal where decision_id=?", id));
        assertThrows(DataAccessException.class, () -> db.update("update journal set cents=1 where decision_id=?", id));
        assertEquals(service.correct(key, id, trace), service.correct(key, id, trace));
        assertThrows(Rejected.class, () -> service.correct(key(), id, trace));
        assertEquals(2, count("select count(*) from journal where decision_id=?", id));
        assertEquals(new Balance(100000, 0, 100000), accounts.balance(token));
    }

    @Test
    void explicitExpiry() {
        var id = authorize(30000).id();
        var key = key();
        assertThrows(Rejected.class, () -> service.transition(key, id, EXPIRED, trace));
        clock.now = clock.now.plusSeconds(3600);
        assertThrows(Rejected.class, () -> service.transition(key(), id, SETTLED, trace));
        assertEquals(service.transition(key, id, EXPIRED, trace), service.transition(key, id, EXPIRED, trace));
        assertThrows(Rejected.class, () -> service.transition(key(), id, EXPIRED, trace));
        assertEquals(100000, accounts.balance(token).available());
    }

    @Test
    void constraintsAndDiscrepancy() {
        assertThrows(DataAccessException.class, () -> db.update("update account set held=-1 where id=?", account));
        db.update("update account set held=1, posted=99999 where id=?", account);
        assertEquals(List.of(new Ledger.Issue(account, "HELD", null), new Ledger.Issue(account, "POSTED", null)),
                ledger.reconcile());
        assertEquals(99999, accounts.balance(token).posted());
        db.update("update account set held=0, posted=100000 where id=?", account);
    }

    @Test
    void lateFaultRollsBackEveryWriteAndRetryWorks() {
        String key = key();
        db.execute("""
                create function reject_receipt() returns trigger language plpgsql as $$
                begin raise exception 'injected write failure'; end $$;
                """);
        try {
            failReceipts();
            assertThrows(DataAccessException.class, () -> service.authorize(key, buy(30000), trace));
            restore();
            assertEquals(0, count("select count(*) from decision where account_id=?", account));
            assertEquals(0, accounts.balance(token).held());
            var id = service.authorize(key, buy(30000), trace).id();
            failReceipts();
            assertThrows(DataAccessException.class, () -> service.transition(key, id, SETTLED, trace));
            restore();
            assertEquals(0, count("select count(*) from journal where decision_id=?", id));
            assertEquals(new Balance(100000, 30000, 70000), accounts.balance(token));
            assertEquals("SETTLED", service.transition(key, id, SETTLED, trace).state());
        } finally {
            restore();
            db.execute("drop function reject_receipt()");
        }
    }

    private void failReceipts() {
        db.execute("create trigger inject before insert on receipt for each row execute function reject_receipt()");
    }

    private void restore() { db.execute("drop trigger if exists inject on receipt"); }

    private List<Outcome> race(Callable<Outcome> first, Callable<Outcome> second) throws Exception {
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> { gate.await(5, TimeUnit.SECONDS); return first.call(); });
            var b = pool.submit(() -> { gate.await(5, TimeUnit.SECONDS); return second.call(); });
            return List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
        }
    }

    @Test
    void simultaneousDuplicates() throws Exception {
        var key = key();
        Callable<Outcome> call = () -> service.authorize(key, buy(30000), trace);
        var pair = race(call, call);
        assertEquals(pair.getFirst(), pair.getLast());
        assertEquals(30000, accounts.balance(token).held());
        assertEquals(1, count("select count(*) from decision where account_id=?", account));
    }

    @Test
    void simultaneousOverspend() throws Exception {
        var pair = race(() -> authorize(60000), () -> authorize(60000));
        assertEquals(List.of("APPROVED", "INSUFFICIENT_FUNDS"),
                pair.stream().map(Outcome::reason).sorted().toList());
        assertEquals(40000, accounts.balance(token).available());
    }

    @Test
    void settleVersusReverse() throws Exception {
        var id = authorize(30000).id();
        var outcomes = race(() -> attempt(id, SETTLED), () -> attempt(id, REVERSED));
        assertEquals(1, outcomes.stream().filter(o -> o.reason().equals("INVALID_TRANSITION")).count());
        boolean settled = outcomes.stream().anyMatch(o -> o.state().equals("SETTLED"));
        assertEquals(settled ? 70000 : 100000, accounts.balance(token).posted());
        assertEquals(0, accounts.balance(token).held());
        assertEquals(settled ? 1 : 0, count("select count(*) from journal where decision_id=?", id));
    }

    private Outcome attempt(UUID id, dev.ippre.hold.State target) {
        try {
            return service.transition(key(), id, target, trace);
        } catch (Rejected e) {
            return new Outcome(id, "CONFLICT", e.getMessage(), "", List.of());
        }
    }

    @Test
    void concurrentVelocityAcrossTokensAndWindowBoundary() throws Exception {
        String alias = "fake_" + letters();
        db.update("insert into instrument values (?,?,true)", alias, account);
        authorize(1);
        authorize(1);
        var pair = race(() -> authorize(1),
                () -> service.authorize(key(), new Purchase(alias, "shop_books", 1, "USD"), trace));
        assertEquals(List.of("APPROVED", "VELOCITY_LIMIT"),
                pair.stream().map(Outcome::reason).sorted().toList());
        assertEquals(3, accounts.balance(token).held());
        clock.now = clock.now.plusSeconds(59);
        assertEquals("VELOCITY_LIMIT", authorize(1).reason());
        clock.now = clock.now.plusSeconds(1);
        assertEquals("APPROVED", authorize(1).reason());
    }

    @Test
    void repeatedDeclinesAndPolicyEvidence() {
        var key = key();
        var purchase = new Purchase(token, "shop_arcade", 75001, "USD");
        var blocked = service.authorize(key, purchase, trace);
        assertEquals(List.of("AMOUNT_LIMIT", "CATEGORY_BLOCKED"), blocked.findings());
        assertEquals("AMOUNT_LIMIT", blocked.reason());
        assertEquals("rules-v1/75000/GAMING/60/3/2", blocked.policy());
        assertEquals(1, count("""
                select count(*) from decision where id=? and reason='AMOUNT_LIMIT'
                and findings='AMOUNT_LIMIT,CATEGORY_BLOCKED' and policy=?
                """, blocked.id(), blocked.policy()));
        assertEquals(blocked, service.authorize(key, purchase, trace));
        assertEquals("INSUFFICIENT_FUNDS", authorize(100001).reason());
        assertEquals(0, accounts.balance(token).held());
        clock.now = clock.now.plusSeconds(59);
        assertEquals("REPEATED_DECLINES", authorize(1).reason());
        clock.now = clock.now.plusSeconds(1);
        assertEquals("APPROVED", authorize(75000).reason());
        assertEquals(blocked, service.authorize(key, purchase, trace));
        assertEquals(4, count("select count(*) from decision where account_id=?", account));
    }

    @Test
    void clockRegressionAndRetry() {
        authorize(10);
        var key = key();
        clock.now = clock.now.minusSeconds(1);
        assertThrows(IllegalStateException.class, () -> service.authorize(key, buy(10), trace));
        assertEquals(10, accounts.balance(token).held());
        clock.now = clock.now.plusSeconds(1);
        assertEquals("APPROVED", service.authorize(key, buy(10), trace).reason());
    }

    @Test
    void concurrentChangedPayload() throws Exception {
        String key = key();
        var pair = race(() -> underKey(key, 30), () -> underKey(key, 50));
        assertEquals(List.of("APPROVED", "KEY_CONFLICT"), pair.stream().map(Outcome::reason).sorted().toList());
        assertEquals(pair.getFirst().reason().equals("APPROVED") ? 30 : 50, accounts.balance(token).held());
    }

    private Outcome underKey(String key, int cents) {
        try {
            return service.authorize(key, buy(cents), trace);
        } catch (Rejected e) {
            return new Outcome(null, "CONFLICT", e.getMessage(), "", List.of());
        }
    }
}
