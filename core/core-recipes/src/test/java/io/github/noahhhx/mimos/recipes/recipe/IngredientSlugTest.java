package io.github.noahhhx.mimos.recipes.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class IngredientSlugTest {

    @Test
    void joinsWordsWithDashes() {
        assertThat(IngredientService.slugWords("Dragon Fruit")).isEqualTo("dragon-fruit");
    }

    @Test
    void collapsesPunctuationRuns() {
        assertThat(IngredientService.slugWords("Salt,  pepper & (herbs)")).isEqualTo("salt-pepper-herbs");
    }

    @Test
    void dropsLeadingAndTrailingSeparators() {
        assertThat(IngredientService.slugWords("--- Oat milk --- ")).isEqualTo("oat-milk");
    }

    @Test
    void isEmptyWithoutWordCharacters() {
        assertThat(IngredientService.slugWords("")).isEmpty();
        assertThat(IngredientService.slugWords("!!! ---")).isEmpty();
    }

    @Test
    void capsAt40CharactersWithoutATrailingDash() {
        String slug = IngredientService.slugWords("a".repeat(39) + " bbbbbbbbbb");
        assertThat(slug).isEqualTo("a".repeat(39));
        assertThat(IngredientService.slugWords("word ".repeat(20)))
                .hasSizeLessThanOrEqualTo(40)
                .doesNotEndWith("-");
        assertThat(IngredientService.slugWords("x".repeat(60))).hasSize(40);
    }

    @Test
    @Timeout(2)
    void longDashRunsAreLinear() {
        assertThat(IngredientService.slugWords("-".repeat(50_000) + "a")).isEqualTo("a");
        assertThat(IngredientService.slugWords("a" + "-".repeat(50_000))).isEqualTo("a");
    }
}
