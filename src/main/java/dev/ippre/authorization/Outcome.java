package dev.ippre.authorization;

import java.util.List;
import java.util.UUID;

public record Outcome(UUID id, String state, String reason, String policy, List<String> findings) {}
