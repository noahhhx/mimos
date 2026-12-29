package io.github.noahhhx.mimos.recipes.recipe;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * The title of a duplicate: the source's title without a trailing copy
 * number, then " (n)" for the smallest n from 1 that no title in use has.
 * A number of one to three digits counts as a copy number, so a year stays.
 */
final class CopyTitle {

    private static final Pattern COPY_NUMBER = Pattern.compile(" \\(\\d{1,3}\\)$");

    private CopyTitle() {}

    /** The title for a copy of a recipe titled {@code source}, given the titles in use. */
    static String of(String source, Set<String> inUse) {
        String base = COPY_NUMBER.matcher(source).replaceFirst("");
        for (int n = 1; ; n++) {
            String suffix = " (" + n + ")";
            String title = fit(base, RecipeService.MAX_TITLE_LENGTH - suffix.length()) + suffix;
            if (!inUse.contains(title)) {
                return title;
            }
        }
    }

    /** The text cut to at most {@code max} chars, without splitting a surrogate pair. */
    private static String fit(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        return text.substring(0, Character.isHighSurrogate(text.charAt(max - 1)) ? max - 1 : max);
    }
}
