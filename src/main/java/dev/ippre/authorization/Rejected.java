package dev.ippre.authorization;

public class Rejected extends RuntimeException {
    public Rejected(String reason) {
        super(reason);
    }
}
