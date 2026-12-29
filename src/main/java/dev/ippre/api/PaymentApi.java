package dev.ippre.api;

import dev.ippre.account.Accounts;
import dev.ippre.authorization.Outcome;
import dev.ippre.authorization.Payments;
import dev.ippre.authorization.Purchase;
import dev.ippre.authorization.Rejected;
import dev.ippre.hold.State;
import dev.ippre.ledger.Ledger;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/v1")
record PaymentApi(Payments payments, Accounts accounts, Ledger ledger) {
    private static final JsonMapper STRICT = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    @PostMapping(value = "/authorizations", consumes = "application/json")
    Outcome authorize(HttpServletRequest request) throws IOException {
        var bytes = request.getInputStream().readNBytes(1025);
        if (bytes.length > 1024) {
            throw new TooLarge();
        }
        Purchase purchase;
        try {
            var json = STRICT.readTree(bytes);
            var cents = json.path("cents");
            if (!json.isObject() || json.size() != 4 || !cents.isIntegralNumber() || !cents.canConvertToLong()) {
                throw new IllegalArgumentException();
            }
            purchase = new Purchase(json.path("token").asString(""), json.path("merchant").asString(""),
                    cents.longValue(), json.path("currency").asString(""));
        } catch (JacksonException e) {
            throw new IllegalArgumentException();
        }
        return payments.authorize(key(request), purchase, (UUID) request.getAttribute(Correlation.HEADER));
    }

    @PostMapping("/authorizations/{id}/{action}")
    Outcome transition(@PathVariable UUID id, @PathVariable String action,
                       HttpServletRequest request) throws IOException {
        if (request.getInputStream().read() != -1) {
            throw new IllegalArgumentException();
        }
        State target = switch (action) {
            case "settle" -> State.SETTLED;
            case "reverse" -> State.REVERSED;
            case "expire" -> State.EXPIRED;
            default -> throw new Rejected("UNKNOWN_ACTION");
        };
        return payments.transition(key(request), id, target, (UUID) request.getAttribute(Correlation.HEADER));
    }

    private static String key(HttpServletRequest request) {
        var keys = Collections.list(request.getHeaders("Idempotency-Key"));
        if (keys.size() != 1) {
            throw new IllegalArgumentException();
        }
        return keys.getFirst();
    }

    @GetMapping("/accounts/{token}")
    Accounts.Balance balance(@PathVariable String token) {
        if (!token.matches("fake_[a-z]{1,32}")) {
            throw new IllegalArgumentException();
        }
        return accounts.balance(token);
    }

    @GetMapping("/reconciliation")
    List<Ledger.Issue> reconcile() {
        return ledger.reconcile();
    }

    static class TooLarge extends RuntimeException {}
}
