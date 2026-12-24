package io.github.noahhhx.mimos.api.support;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Payloads for recipes with options (ADR-0045), built as the API takes them.
 * The base recipe is a pizza of 2 servings: 200 g of flour (728 kcal), a typed
 * 500 kcal per serving when {@link #pizza} is MANUAL, and two steps.
 */
public final class TestOptions {

    private TestOptions() {}

    public static Map<String, Object> pizza(String title, String source, @Nullable List<Map<String, Object>> groups) {
        Map<String, Object> input = new HashMap<>();
        input.put("title", title);
        input.put("description", "Written by the recipe options tests.");
        input.put("servings", 2);
        input.put("tags", List.of());
        input.put("nutritionSource", source);
        if (source.equals("MANUAL")) {
            input.put("nutrition", Map.of("calories", 500, "proteinG", 20, "carbsG", 60, "fatG", 18));
        }
        input.put("ingredients", List.of(line(200, "g", "Flour", "all-purpose-flour")));
        input.put("steps", List.of(Map.of("instruction", "Top it."), Map.of("instruction", "Bake it.")));
        if (groups != null) {
            input.put("optionGroups", groups);
        }
        return input;
    }

    public static Map<String, Object> line(double quantity, @Nullable String unit, String name, @Nullable String slug) {
        Map<String, Object> line = new HashMap<>();
        line.put("quantity", quantity);
        if (unit != null) {
            line.put("unit", unit);
        }
        line.put("name", name);
        if (slug != null) {
            line.put("catalogSlug", slug);
        }
        return line;
    }

    public static Map<String, Object> recipeLine(double servings, String name, Object recipeId) {
        Map<String, Object> line = line(servings, "servings", name, null);
        line.put("recipeId", recipeId);
        return line;
    }

    public static Map<String, Object> step(int afterStep, String instruction) {
        return Map.of("afterStep", afterStep, "instruction", instruction);
    }

    public static Map<String, Object> option(String name, List<Map<String, Object>> lines) {
        return option(null, name, lines, List.of());
    }

    public static Map<String, Object> option(
            @Nullable Object id, String name, List<Map<String, Object>> lines, List<Map<String, Object>> steps) {
        Map<String, Object> option = new HashMap<>();
        if (id != null) {
            option.put("id", id);
        }
        option.put("name", name);
        option.put("ingredients", lines);
        option.put("steps", steps);
        return option;
    }

    @SafeVarargs
    public static Map<String, Object> group(String kind, @Nullable String name, Map<String, Object>... options) {
        Map<String, Object> group = new HashMap<>();
        group.put("kind", kind);
        if (name != null) {
            group.put("name", name);
        }
        group.put("options", new ArrayList<>(List.of(options)));
        return group;
    }

    /** 100 g of mozzarella: 150 kcal per serving of 2 (11.1 g protein, 1.1 g carbs, 11.2 g fat), plus a step. */
    public static Map<String, Object> cheese(@Nullable UUID id) {
        return option(
                id,
                "Cheese",
                List.of(line(100, "g", "Mozzarella", "mozzarella")),
                List.of(step(1, "Scatter the cheese.")));
    }

    /** 2 eggs: 72 kcal per serving of 2 (6.3 g protein, 0.4 g carbs, 4.8 g fat), and a step before the first. */
    public static Map<String, Object> egg(@Nullable UUID id) {
        return option(
                id, "Egg", List.of(line(2, null, "Egg", "egg")), List.of(step(0, "Beat the eggs into the dough.")));
    }

    /** 20 ml of olive oil: 81 kcal per serving of 2 (9.2 g fat). */
    public static Map<String, Object> richCrust(@Nullable UUID id) {
        return option(id, "Rich crust", List.of(line(20, "ml", "Olive oil", "olive-oil")), List.of());
    }
}
