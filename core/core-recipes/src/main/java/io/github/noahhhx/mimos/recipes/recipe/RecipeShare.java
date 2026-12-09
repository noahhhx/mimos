package io.github.noahhhx.mimos.recipes.recipe;

import java.time.Instant;

/** A recipe's share link (ADR-0037): the secret token and when it was made. */
public record RecipeShare(String token, Instant createdAt) {}
