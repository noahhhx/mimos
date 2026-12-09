package io.github.noahhhx.mimos.recipes.recipe;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What the copies of recipes and household ingredients are called, so a
 * copy's lines link to the copies of what the originals linked (ADR-0011,
 * ADR-0037). A link to anything not copied is left as it is.
 */
public final class LinkRemap {

    private final Map<UUID, UUID> recipes = new HashMap<>();
    private final Map<String, String> ingredients = new HashMap<>();

    public void recipe(UUID original, UUID copy) {
        recipes.put(original, copy);
    }

    public @Nullable UUID recipe(UUID original) {
        return recipes.get(original);
    }

    public int recipeCount() {
        return recipes.size();
    }

    public void ingredient(String original, String copy) {
        ingredients.put(original, copy);
    }

    public @Nullable String ingredient(String original) {
        return ingredients.get(original);
    }

    public boolean hasIngredient(String original) {
        return ingredients.containsKey(original);
    }

    /** The line with its recipe or ingredient link moved to the copy, when there is one. */
    public Ingredient relink(Ingredient line) {
        UUID recipe = line.recipeId() == null ? null : recipes.get(line.recipeId());
        String ingredient = line.catalogSlug() == null ? null : ingredients.get(line.catalogSlug());
        if (recipe == null && ingredient == null) {
            return line;
        }
        return new Ingredient(
                line.quantity(),
                line.unit(),
                line.name(),
                line.note(),
                ingredient == null ? line.catalogSlug() : ingredient,
                recipe == null ? line.recipeId() : recipe);
    }

    public List<Ingredient> relink(List<Ingredient> lines) {
        return lines.stream().map(this::relink).toList();
    }
}
