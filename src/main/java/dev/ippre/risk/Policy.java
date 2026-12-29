package dev.ippre.risk;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ippre.risk")
public record Policy(long maxCents, String blockedCategory, int windowSeconds,
                     int approvalLimit, int declineLimit) {
    public Policy {
        if (maxCents < 1 || windowSeconds < 1 || windowSeconds > 86400
                || approvalLimit < 1 || declineLimit < 1
                || blockedCategory == null || !blockedCategory.matches("[A-Z]{1,24}")) {
            throw new IllegalArgumentException("Invalid synthetic risk configuration");
        }
    }

    public String version() {
        return "rules-v1/" + maxCents + "/" + blockedCategory + "/" + windowSeconds
                + "/" + approvalLimit + "/" + declineLimit;
    }

    public List<String> evaluate(long cents, String category, long approvals, long declines) {
        var hits = new ArrayList<String>();
        if (cents > maxCents) {
            hits.add("AMOUNT_LIMIT");
        }
        if (blockedCategory.equals(category)) {
            hits.add("CATEGORY_BLOCKED");
        }
        if (approvals >= approvalLimit) {
            hits.add("VELOCITY_LIMIT");
        }
        if (declines >= declineLimit) {
            hits.add("REPEATED_DECLINES");
        }
        return List.copyOf(hits);
    }
}
