package dev.ippre.authorization;

public record Purchase(String token, String merchant, long cents, String currency) {
    public Purchase {
        if (token == null || !token.matches("fake_[a-z]{1,32}")
                || merchant == null || !merchant.matches("shop_[a-z]{1,24}")
                || cents <= 0 || !"USD".equals(currency)) {
            throw new IllegalArgumentException("INVALID_PURCHASE");
        }
    }

    public String fingerprint() {
        return String.join("|", token, merchant, Long.toString(cents), currency);
    }
}
