package io.github.noahhhx.mimos.planning.plan;

import java.util.UUID;

/** An option a recipe is planned with, named for display (ADR-0045). */
public record PlannedOption(UUID id, String name) {}
