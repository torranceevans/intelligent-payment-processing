package dev.ippre.account;

public record Account(long id, boolean active, boolean enabled, long posted, long held) {
    public Account {
        if (held < 0 || posted < held) {
            throw new IllegalStateException("Invalid balance");
        }
    }

    public long available() {
        return posted - held;
    }
}
