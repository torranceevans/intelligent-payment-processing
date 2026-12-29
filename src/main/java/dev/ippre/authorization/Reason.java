package dev.ippre.authorization;

import dev.ippre.account.Account;

public enum Reason {
    APPROVED, ACCOUNT_INACTIVE, INSTRUMENT_DISABLED, INSUFFICIENT_FUNDS;

    public static Reason eligibility(Account account, Purchase purchase) {
        if (!account.active()) {
            return ACCOUNT_INACTIVE;
        }
        if (!account.enabled()) {
            return INSTRUMENT_DISABLED;
        }
        return purchase.cents() > account.available() ? INSUFFICIENT_FUNDS : APPROVED;
    }
}
