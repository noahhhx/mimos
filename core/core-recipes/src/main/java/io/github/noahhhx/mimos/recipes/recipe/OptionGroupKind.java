package io.github.noahhhx.mimos.recipes.recipe;

/** How a group of options is picked from (ADR-0045). Picking nothing is always allowed. */
public enum OptionGroupKind {
    /** Named versions of the recipe: at most one picked. The only group a recipe has, and it has no name. */
    VERSION,
    /** A named group from which at most one option is picked. */
    PICK_ONE,
    /** A named group from which any number of options are picked. */
    PICK_ANY
}
