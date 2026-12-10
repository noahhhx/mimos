package io.github.noahhhx.mimos.planning.plan;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A note on one day or a run of days, owned by the household and not tied to a week (ADR-0038). */
public record PlanNote(
        UUID id, UUID householdId, LocalDate startDate, LocalDate endDate, String text, Instant createdAt) {}
