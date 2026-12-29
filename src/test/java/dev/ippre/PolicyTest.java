package dev.ippre;

import static org.junit.jupiter.api.Assertions.*;

import dev.ippre.risk.Policy;
import java.util.List;
import org.junit.jupiter.api.Test;

class PolicyTest {
    private final Policy policy = new Policy(100, "BOOKS", 10, 2, 3);

    @Test
    void boundariesAndCombinedOrder() {
        assertEquals(List.of(), policy.evaluate(100, "GAMING", 1, 2));
        assertEquals(List.of("AMOUNT_LIMIT"), policy.evaluate(101, "GAMING", 0, 0));
        assertEquals(List.of("CATEGORY_BLOCKED"), policy.evaluate(50, "BOOKS", 0, 0));
        assertEquals(List.of("VELOCITY_LIMIT"), policy.evaluate(50, "GAMING", 2, 0));
        assertEquals(List.of("REPEATED_DECLINES"), policy.evaluate(50, "GAMING", 0, 3));
        assertEquals(List.of("AMOUNT_LIMIT", "CATEGORY_BLOCKED", "VELOCITY_LIMIT", "REPEATED_DECLINES"),
                policy.evaluate(101, "BOOKS", 2, 3));
        assertNotEquals(policy.version(), new Policy(101, "BOOKS", 10, 2, 3).version());
    }

    @Test
    void invalidConfigurationFailsClosed() {
        assertThrows(IllegalArgumentException.class, () -> new Policy(0, "BOOKS", 10, 2, 3));
        assertThrows(IllegalArgumentException.class, () -> new Policy(1, "", 10, 2, 3));
        assertThrows(IllegalArgumentException.class, () -> new Policy(1, "BOOKS", 0, 2, 3));
        assertThrows(IllegalArgumentException.class, () -> new Policy(1, "BOOKS", 10, 0, 3));
        assertThrows(IllegalArgumentException.class, () -> new Policy(1, "BOOKS", 10, 2, 0));
    }
}
