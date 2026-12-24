import type {
  IngredientQuantity,
  Nutrition,
  PlannedOption,
  RecipeDetail,
  RecipeOption,
  RecipeOptionGroup,
  RecipeOptionStep,
  RecipeStep,
} from "@mimos/api-client";

/**
 * Recipe options (ADR-0045), the one place their rules live: which options
 * a pick leaves, what the recipe becomes with them, and how they read. A
 * screen asks this module and has no option rules of its own. The Android
 * app repeats it from `libraries/test-cases/recipe-options.json`.
 *
 * Servers before options leave `optionGroups`, `options`, and `hasOptions`
 * out; that is the same as none.
 */

type Groups = readonly RecipeOptionGroup[];

/** What the cook's view and the shopping, plan, and log read: a recipe line, with where it came from. */
export type ViewLine = IngredientQuantity & {
  /** Stable while picks change: its place in the recipe, or the option's id and its place in the option. */
  key: string;
  /** The heading it goes under: its version's name, or "Extras" for every other option; absent for the recipe's own. */
  from?: string;
};

export type ViewStep = RecipeStep & {
  key: string;
  /** The name of the option it came from; absent for the recipe's own. */
  from?: string;
};

/** A recipe with its picked options merged in: a plain recipe. */
export type OptionedRecipe<R> = Omit<R, "ingredients" | "ingredientNutrition" | "steps" | "nutrition"> & {
  ingredients: ViewLine[];
  ingredientNutrition: Nutrition[];
  steps: ViewStep[];
  nutrition: Nutrition;
};

type Source = Pick<RecipeDetail, "ingredients" | "steps" | "nutrition"> &
  Partial<Pick<RecipeDetail, "ingredientNutrition" | "optionGroups">>;

/** A recipe's option groups; none for a server that does not know them. */
export function groupsOf(recipe: { optionGroups?: Groups | null }): Groups {
  return recipe.optionGroups ?? [];
}

/** Whether a recipe, in full or in a list, has options to pick. */
export function hasOptions(recipe: { hasOptions?: boolean | null; optionGroups?: Groups | null }): boolean {
  return recipe.hasOptions === true || groupsOf(recipe).some((group) => group.options.length > 0);
}

/** A group is a recipe's versions, and so is shown as tabs or a select, not tiles. */
export function isVersions(group: RecipeOptionGroup): boolean {
  return group.kind === "VERSION";
}

/** What a group is called: its name, or "Versions". */
export function groupName(group: RecipeOptionGroup): string {
  return isVersions(group) ? "Versions" : (group.name ?? "");
}

/** The rule a group is picked by, as the tile's group says it. */
export function pickRule(group: RecipeOptionGroup): "Pick one" | "Pick any" {
  return group.kind === "PICK_ANY" ? "Pick any" : "Pick one";
}

/**
 * The picks that stand: ids the recipe has, in the recipe's order, with at
 * most one from each group that takes one (the group's first, as the server
 * reads it, whatever the order given). Whatever else
 * was asked for, a stale id from a link or a stored tab included, is dropped.
 */
export function pickedIds(groups: Groups, ids: readonly string[]): string[] {
  return groups.flatMap((group) => {
    const here = group.options.filter((option) => ids.includes(option.id)).map((option) => option.id);
    return group.kind === "PICK_ANY" ? here : here.slice(0, 1);
  });
}

/**
 * The picks after choosing `optionId`: VERSION and PICK_ONE replace what the
 * group had, and choosing the picked one again clears it; PICK_ANY toggles.
 * An id no group has changes nothing.
 */
export function togglePick(groups: Groups, picked: readonly string[], optionId: string): string[] {
  const group = groups.find((each) => each.options.some((option) => option.id === optionId));
  if (!group) {
    return pickedIds(groups, picked);
  }
  const here = new Set(group.options.map((option) => option.id));
  const rest = picked.filter((id) => !here.has(id));
  const on = picked.includes(optionId);
  if (group.kind === "PICK_ANY") {
    return pickedIds(groups, on ? picked.filter((id) => id !== optionId) : [...picked, optionId]);
  }
  return pickedIds(groups, on ? rest : [...rest, optionId]);
}

/** The picked options themselves, in the recipe's order. */
function pickedOptions(groups: Groups, ids: readonly string[]): RecipeOption[] {
  const picked = new Set(pickedIds(groups, ids));
  return groups.flatMap((group) => group.options.filter((option) => picked.has(option.id)));
}

/** The ids of the options a planned meal has; none for a server that does not know them. */
export function plannedOptionIds(entry: { options?: readonly PlannedOption[] | null }): string[] {
  return (entry.options ?? []).map((option) => option.id);
}

/** The names of the options a planned meal has, as the ledger and the home page say them. */
export function plannedOptionNames(entry: { options?: readonly PlannedOption[] | null }): string {
  return (entry.options ?? []).map((option) => option.name).join(", ");
}

/** What picking an option adds per serving, in kcal; absent when the option does not know. */
export function addedKcal(option: Pick<RecipeOption, "nutrition">): number | undefined {
  return option.nutrition?.calories ?? undefined;
}

/**
 * The recipe with `optionIds` picked, as a plain recipe: the option lines
 * after the recipe's, each option's steps after the step it names (0 is
 * before the first; past the end is the end) in the recipe's option order,
 * and nutrition per serving that is the recipe's plus each option's. A
 * value the recipe does not know stays unknown, and one an option does not
 * know adds nothing. With nothing picked the nutrition is the recipe's own.
 */
export function withOptions<R extends Source>(recipe: R, optionIds: readonly string[]): OptionedRecipe<R> {
  const options = pickedOptions(groupsOf(recipe), optionIds);
  const baseNutrition = recipe.ingredientNutrition ?? [];
  const ingredients: ViewLine[] = recipe.ingredients.map((line, index) => ({ ...line, key: String(index) }));
  const steps: ViewStep[] = recipe.steps.map((step, index) => ({ ...step, key: String(index) }));
  if (options.length === 0) {
    return { ...recipe, ingredients, steps, ingredientNutrition: [...baseNutrition], nutrition: recipe.nutrition };
  }

  // The nutrition lines stay level with the ingredient lines, a recipe that types its own nutrition included.
  const ingredientNutrition: Nutrition[] = recipe.ingredients.map((_, index) => baseNutrition[index] ?? {});
  const versions = groupsOf(recipe).some(isVersions);
  for (const option of options) {
    const from = versions ? option.name : "Extras";
    option.ingredients.forEach((line, index) => {
      ingredients.push({ ...line, key: `${option.id}:${index}`, from });
      ingredientNutrition.push(option.ingredientNutrition?.[index] ?? {});
    });
  }

  const merged: ViewStep[] = [];
  const last = recipe.steps.length;
  const after = (step: RecipeOptionStep) => Math.min(Math.max(0, step.afterStep), last);
  for (let position = 0; position <= last; position++) {
    if (position > 0) {
      merged.push(steps[position - 1]);
    }
    for (const option of options) {
      option.steps.forEach((step, index) => {
        if (after(step) === position) {
          merged.push({ instruction: step.instruction, key: `${option.id}:${index}`, from: option.name });
        }
      });
    }
  }

  return {
    ...recipe,
    ingredients,
    steps: merged,
    ingredientNutrition,
    nutrition: addNutrition(
      recipe.nutrition,
      options.map((option) => option.nutrition),
    ),
  };
}

const FIELDS = ["calories", "proteinG", "carbsG", "fatG"] as const;

/** `base` plus what each of `extras` knows, to a tenth; a value `base` lacks stays unknown. */
function addNutrition(base: Nutrition, extras: readonly (Nutrition | undefined)[]): Nutrition {
  const sum: Nutrition = {};
  for (const field of FIELDS) {
    const start = base[field];
    if (start != null) {
      const added = extras.reduce((total, extra) => total + (extra?.[field] ?? 0), start);
      sum[field] = Math.round(added * 10) / 10;
    }
  }
  return sum;
}

/**
 * The `?options=` of a link from a planned meal to its recipe: the meal's
 * own picks, and when none are picked the empty list, which the recipe opens
 * with instead of the picks the tab stored. Only planned meals' links carry it.
 */
export function optionsSearch(ids: readonly string[]): string {
  return `?options=${ids.join(",")}`;
}

/** The ids in a `?options=` value; what is not an id of the recipe is dropped later, by `pickedIds`. */
export function parseOptionsQuery(value: string | null): string[] {
  return (value ?? "").split(",").filter((id) => id !== "");
}
