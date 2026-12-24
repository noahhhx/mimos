package io.github.noahhhx.mimos.recipes.recipe;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** Options to pick from, in display order. The name is null for a {@link OptionGroupKind#VERSION} group. */
public record RecipeOptionGroup(
        OptionGroupKind kind, @Nullable String name, List<RecipeOption> options) {}
