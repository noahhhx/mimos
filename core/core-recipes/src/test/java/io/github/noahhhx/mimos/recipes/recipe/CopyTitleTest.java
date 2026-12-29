package io.github.noahhhx.mimos.recipes.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class CopyTitleTest {

    @Test
    void numbersTheFirstCopy() {
        assertThat(CopyTitle.of("Bread", Set.of("Bread"))).isEqualTo("Bread (1)");
    }

    @Test
    void takesTheSmallestFreeNumber() {
        assertThat(CopyTitle.of("Bread", Set.of("Bread", "Bread (1)", "Bread (3)")))
                .isEqualTo("Bread (2)");
    }

    @Test
    void copyOfACopyReplacesItsNumber() {
        assertThat(CopyTitle.of("Bread (1)", Set.of("Bread", "Bread (1)"))).isEqualTo("Bread (2)");
    }

    @Test
    void keepsAYearAndOtherTrailingText() {
        assertThat(CopyTitle.of("Cake (1970)", Set.of())).isEqualTo("Cake (1970) (1)");
        assertThat(CopyTitle.of("Cake (1) with icing", Set.of())).isEqualTo("Cake (1) with icing (1)");
    }

    @Test
    void stripsOneToThreeDigits() {
        assertThat(CopyTitle.of("Bread (123)", Set.of())).isEqualTo("Bread (1)");
    }

    @Test
    void staysWithinTheTitleLimit() {
        String title = CopyTitle.of("a".repeat(RecipeService.MAX_TITLE_LENGTH), Set.of());

        assertThat(title).hasSize(RecipeService.MAX_TITLE_LENGTH).endsWith("a (1)");
    }

    @Test
    void doesNotSplitASurrogatePair() {
        String source = "a".repeat(RecipeService.MAX_TITLE_LENGTH - 5) + "\uD83C\uDF5E";

        String title = CopyTitle.of(source, Set.of());

        assertThat(title)
                .hasSizeLessThanOrEqualTo(RecipeService.MAX_TITLE_LENGTH)
                .endsWith("a (1)");
    }
}
