package dev.ippre.hold;

import java.time.Instant;

public enum State {
    HELD, REVERSED, EXPIRED, SETTLED;

    public boolean canMoveTo(State target, Instant deadline, Instant now) {
        if (this != HELD) {
            return false;
        }
        return switch (target) {
            case EXPIRED -> !now.isBefore(deadline);
            case REVERSED, SETTLED -> now.isBefore(deadline);
            case HELD -> false;
        };
    }
}
