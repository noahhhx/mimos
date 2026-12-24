import type {
  IngredientQuantity,
  NutritionEstimateInput,
  NutritionSource,
  RecipeDetail,
  RecipeInput,
  RecipeOption,
  RecipeOptionGroupInput,
  RecipeOptionInput,
} from "@mimos/api-client";

/**
 * The recipe form's values as typed (every field a string), and their
 * translation into the API's `RecipeInput`. The browser enforces each
 * input's own constraints (required, min/max, whole numbers); this checks
 * what spans fields — ingredient and step rows — so the form can name the
 * row at fault instead of passing on the API's whole-recipe message.
 */

/**
 * What a line counts as for calculated nutrition: `catalogSlug`, the
 * catalog ingredient it is (ADR-0015), or `recipeId`, one of the user's
 * own recipes, in servings (ADR-0018); never both. Both are absent until
 * linked or decided, and `catalogSlug` is "" once its author chose not to
 * count the line, so it is not linked again by name.
 */
export type IngredientRow = {
  quantity: string;
  unit: string;
  name: string;
  note?: string;
  catalogSlug?: string;
  recipeId?: string;
};

/** A step an option adds, as typed: the number of the recipe's step it comes after ("0" is before the first). */
export type OptionStepRow = { afterStep: string; instruction: string };

/** A version or an option as typed. `id` is set once the recipe has it, and is sent back so planned meals keep it. */
export type OptionValues = { id?: string; name: string; ingredients: IngredientRow[]; steps: OptionStepRow[] };

/** A group of Build your own: what it is called, and whether one or any of its options are picked. */
export type GroupValues = { name: string; kind: "PICK_ONE" | "PICK_ANY"; options: OptionValues[] };

/**
 * How a recipe has options (ADR-0045): none, Versions, or Build your own.
 * Both lists are kept whichever style is chosen, so switching never loses
 * what was typed; only the chosen style's are saved.
 */
export type OptionStyle = "NONE" | "VERSIONS" | "BUILD";
export type OptionsValues = {
  style: OptionStyle;
  versions: OptionValues[];
  groups: GroupValues[];
  /** Set once the versions and a single Pick one group are one list typed in two styles; see `withStyle`. */
  linked?: true;
};

export type RecipeFormValues = {
  title: string;
  description: string;
  servings: string;
  prepMinutes: string;
  cookMinutes: string;
  tags: string;
  nutritionSource: NutritionSource;
  calories: string;
  proteinG: string;
  carbsG: string;
  fatG: string;
  ingredients: IngredientRow[];
  steps: string[];
  options: OptionsValues;
};

/** The units the form offers: metric only (ADR-0015), with "" for a count of pieces ("2 eggs"), shown as "pieces". */
export const UNITS = ["", "g", "kg", "ml", "l", "tsp", "tbsp"];

/** The unit a line that is one of the user's recipes counts in (ADR-0018). */
export const SERVINGS = "servings";

/** The unit that counts all of a linked recipe's servings: "1 recipe" of a 6-serving focaccia is 6 (ADR-0018). */
export const RECIPE = "recipe";

/**
 * The unit choices for a row: the metric units, servings or the whole recipe for a row that
 * is one of the user's recipes, plus the unit an older recipe was written
 * in ("cups"), so editing the recipe keeps it.
 */
export function unitChoices(current: string, isRecipe = false): string[] {
  const units = isRecipe || current === SERVINGS || current === RECIPE ? [...UNITS, SERVINGS, RECIPE] : UNITS;
  return units.includes(current) ? units : [...units, current];
}

export const EMPTY_INGREDIENT: IngredientRow = { quantity: "", unit: "", name: "" };

export function formValuesOf(recipe?: RecipeDetail): RecipeFormValues {
  const text = (value: number | null | undefined) => (value == null ? "" : String(value));
  return {
    title: recipe?.title ?? "",
    description: recipe?.description ?? "",
    servings: recipe ? String(recipe.servings) : "4",
    prepMinutes: text(recipe?.prepMinutes),
    cookMinutes: text(recipe?.cookMinutes),
    tags: recipe?.tags.join(", ") ?? "",
    nutritionSource: recipe?.nutritionSource ?? "INGREDIENTS",
    calories: text(recipe?.nutrition?.calories),
    proteinG: text(recipe?.nutrition?.proteinG),
    carbsG: text(recipe?.nutrition?.carbsG),
    fatG: text(recipe?.nutrition?.fatG),
    ingredients: recipe?.ingredients.length ? recipe.ingredients.map(rowOf) : [{ ...EMPTY_INGREDIENT }],
    steps: recipe?.steps.length ? recipe.steps.map((s) => s.instruction) : [""],
    options: optionsOf(recipe),
  };
}

function rowOf(line: IngredientQuantity): IngredientRow {
  return {
    quantity: line.quantity == null ? "" : String(line.quantity),
    unit: metricOrAsWritten(line.unit ?? ""),
    name: line.name,
    ...(line.note ? { note: line.note } : {}),
    ...linkFieldsOf(line),
  };
}

function optionRowOf(option: RecipeOption): OptionValues {
  return {
    id: option.id,
    name: option.name,
    ingredients: option.ingredients.map(rowOf),
    steps: option.steps.map((step) => ({ afterStep: String(step.afterStep), instruction: step.instruction })),
  };
}

/** A recipe's options as typed: its versions, or its groups, or neither (a server before options sends none). */
function optionsOf(recipe?: RecipeDetail): OptionsValues {
  const groups = (recipe?.optionGroups ?? []).filter((group) => group.options.length > 0);
  const versions = groups.find((group) => group.kind === "VERSION");
  if (versions) {
    return { style: "VERSIONS", versions: versions.options.map(optionRowOf), groups: [] };
  }
  if (groups.length > 0) {
    return {
      style: "BUILD",
      versions: [],
      groups: groups.map((group) => ({
        name: group.name ?? "",
        kind: group.kind === "PICK_ANY" ? "PICK_ANY" : "PICK_ONE",
        options: group.options.map(optionRowOf),
      })),
    };
  }
  return { style: "NONE", versions: [], groups: [] };
}

/** A version or option with a row and no steps, to start typing in. */
export function emptyOption(): OptionValues {
  return { name: "", ingredients: [{ ...EMPTY_INGREDIENT }], steps: [] };
}

export function emptyGroup(): GroupValues {
  return { name: "", kind: "PICK_ONE", options: [emptyOption()] };
}

/** Whether anything was typed into a row; an untouched one is not an ingredient. */
function rowTouched(row: IngredientRow): boolean {
  return row.name.trim() !== "" || row.unit.trim() !== "" || row.quantity.trim() !== "";
}

function optionTouched(option: OptionValues): boolean {
  return (
    option.name.trim() !== "" ||
    option.ingredients.some(rowTouched) ||
    option.steps.some((step) => step.instruction.trim() !== "")
  );
}

function groupTouched(group: GroupValues): boolean {
  return group.name.trim() !== "" || group.options.some(optionTouched);
}

/**
 * The options after choosing a style. Typed options are kept, never
 * dropped. Versions are a single Pick one group's options, so they carry
 * over both ways: versions become one Pick one group when no group was
 * typed, and a single Pick one group becomes the versions when none were
 * typed or the two are already one (`linked`). From then on whichever style
 * was being edited flows into the other on the next switch, so going there
 * and back keeps every edit. Anything else that cannot carry over waits
 * under its own style.
 */
export function withStyle(options: OptionsValues, style: OptionStyle): OptionsValues {
  let { versions, groups } = options;
  let linked = options.linked === true;
  const single = groups.length === 1 && groups[0].kind === "PICK_ONE" && groups[0].options.some(optionTouched);
  if (style === "VERSIONS") {
    if (single && ((options.style === "BUILD" && linked) || !versions.some(optionTouched))) {
      versions = groups[0].options;
      linked = true;
    }
    if (versions.length === 0) {
      versions = [emptyOption()];
    }
  }
  if (style === "BUILD") {
    if (options.style === "VERSIONS" && linked && groups.length === 1 && groups[0].kind === "PICK_ONE") {
      groups = [{ ...groups[0], options: versions }];
    } else if (!groups.some(groupTouched) && versions.some(optionTouched)) {
      groups = [{ name: "Version", kind: "PICK_ONE", options: versions }];
      linked = true;
    }
    if (groups.length === 0) {
      groups = [emptyGroup()];
    }
  }
  return { style, versions, groups, ...(linked ? { linked } : {}) };
}

/** The `RecipeInput` for these values, or every problem with them, one per row at fault. */
export function toRecipeInput(values: RecipeFormValues): { input: RecipeInput } | { errors: string[] } {
  const errors: string[] = [];
  if (values.title.trim() === "") {
    errors.push("Give the recipe a title.");
  }
  if (values.description.trim() === "") {
    errors.push("Give the recipe a description.");
  }

  const ingredients = linesOf(values.ingredients, (n) => `Ingredient ${n}`, errors);
  if (ingredients.length === 0) {
    errors.push("Add at least one ingredient.");
  }

  const steps = values.steps
    .map((step) => step.trim())
    .filter((step) => step !== "")
    .map((instruction) => ({ instruction }));
  if (steps.length === 0) {
    errors.push("Add at least one step.");
  }

  const optionGroups = optionGroupsOf(values.options, values.steps, errors);

  if (errors.length > 0) {
    return { errors };
  }
  return {
    input: {
      title: values.title.trim(),
      description: values.description.trim(),
      servings: Number(values.servings),
      prepMinutes: optionalNumber(values.prepMinutes),
      cookMinutes: optionalNumber(values.cookMinutes),
      tags: [
        ...new Set(
          values.tags
            .split(",")
            .map((tag) => tag.trim().toLowerCase())
            .filter((tag) => tag !== ""),
        ),
      ],
      nutrition: {
        calories: optionalNumber(values.calories),
        proteinG: optionalNumber(values.proteinG),
        carbsG: optionalNumber(values.carbsG),
        fatG: optionalNumber(values.fatG),
      },
      nutritionSource: values.nutritionSource,
      ingredients,
      steps,
      optionGroups,
    },
  };
}

/**
 * The ingredient lines of some rows, leaving out untouched ones. A problem
 * is named by `label(n)`, the row's place counted from 1 among the rows
 * as typed, so it points at what the author sees.
 */
function linesOf(rows: IngredientRow[], label: (row: number) => string, errors: string[]): IngredientQuantity[] {
  const lines: IngredientQuantity[] = [];
  rows.forEach((row, index) => {
    if (!rowTouched(row)) {
      return; // An untouched row, not an ingredient.
    }
    const name = row.name.trim();
    const amount = row.quantity.trim();
    const unit = row.unit.trim();
    const place = label(index + 1);
    if (name === "") {
      errors.push(`${place} needs a name.`);
    }
    const quantity = amount === "" ? undefined : Number(amount);
    if (quantity !== undefined && !(Number.isFinite(quantity) && quantity > 0)) {
      errors.push(`${place}'s amount must be more than 0, or blank.`);
    }
    const note = row.note?.trim() ?? "";
    lines.push({
      quantity,
      unit: unit === "" ? undefined : unit,
      name,
      ...(note !== "" ? { note } : {}),
      ...linkFieldsOf(row),
    });
  });
  return lines;
}

/**
 * What the options send: nothing for None, one VERSION group for Versions,
 * the groups for Build your own. Untouched versions, options, and groups
 * are left out. `rows` are the form's step rows, blank ones too: an option's
 * step goes after one of them, or at the end.
 */
function optionGroupsOf(options: OptionsValues, rows: readonly string[], errors: string[]): RecipeOptionGroupInput[] {
  if (options.style === "VERSIONS") {
    const sent = sentOptions(options.versions, "Version", "versions", rows, errors);
    return sent.length > 0 ? [{ kind: "VERSION", options: sent }] : [];
  }
  if (options.style !== "BUILD") {
    return [];
  }
  const groups: RecipeOptionGroupInput[] = [];
  options.groups.forEach((group, index) => {
    if (!groupTouched(group)) {
      return;
    }
    const name = group.name.trim();
    const label = name === "" ? `Group ${index + 1}` : name;
    if (name === "") {
      errors.push(`${label} needs a name.`);
    }
    const sent = sentOptions(group.options, "Option", `options in ${label}`, rows, errors, ` in ${label}`);
    if (sent.length === 0) {
      errors.push(`${label} needs an option.`);
    }
    groups.push({ kind: group.kind, name, options: sent });
  });
  return groups;
}

/** The options of one group, each with its problems named by its name, or its place when it has none. */
function sentOptions(
  options: OptionValues[],
  noun: "Version" | "Option",
  plural: string,
  rows: readonly string[],
  errors: string[],
  where = "",
): RecipeOptionInput[] {
  const sent: RecipeOptionInput[] = [];
  const seen = new Map<string, string>();
  const repeated = new Set<string>();
  options.forEach((option, index) => {
    if (!optionTouched(option)) {
      return;
    }
    const name = option.name.trim();
    const label = name === "" ? `${noun} ${index + 1}${where}` : `${noun} "${name}"${where}`;
    if (name === "") {
      errors.push(`${label} needs a name.`);
    } else if (seen.has(name.toLowerCase())) {
      repeated.add(seen.get(name.toLowerCase()) ?? name);
    } else {
      seen.set(name.toLowerCase(), name);
    }
    const ingredients = linesOf(option.ingredients, (n) => `${label}, ingredient ${n}`, errors);
    const steps = option.steps
      .filter((step) => step.instruction.trim() !== "")
      .map((step) => ({ afterStep: afterStepOf(step.afterStep, rows), instruction: step.instruction.trim() }));
    if (ingredients.length === 0 && steps.length === 0) {
      errors.push(`${label} needs an ingredient or a step.`);
    }
    sent.push({ ...(option.id ? { id: option.id } : {}), name, ingredients, steps });
  });
  for (const name of repeated) {
    errors.push(`Two ${plural} are called "${name}".`);
  }
  return sent;
}

/**
 * The step an option's step comes after, as the form numbers its rows ("0" is
 * before the first), as the recipe numbers its steps once blank rows are left
 * out: how many written steps lie in the rows up to it. Past the last row is the end.
 */
function afterStepOf(typed: string, rows: readonly string[]): number {
  const number = Math.floor(Number(typed));
  const upTo = Number.isFinite(number) ? Math.min(Math.max(number, 0), rows.length) : 0;
  return rows.slice(0, upTo).filter((row) => row.trim() !== "").length;
}

/** The numbers an option's step can come after: 0 and each step row's own number, plus the one typed if it is past them. */
export function afterStepChoices(typed: string, rowCount: number): string[] {
  const choices = Array.from({ length: rowCount + 1 }, (_, n) => String(n));
  return choices.includes(typed) ? choices : [...choices, typed];
}

/**
 * The options after step row `index` (from 0) is deleted: what came after a
 * later row moves up by one, and what came after the deleted row itself
 * comes after the one before it. Versions and groups alike.
 */
export function withStepRemoved(options: OptionsValues, index: number): OptionsValues {
  const removed = index + 1;
  const moved = (option: OptionValues): OptionValues => ({
    ...option,
    steps: option.steps.map((step) => {
      const after = Math.floor(Number(step.afterStep));
      return Number.isFinite(after) && after >= removed ? { ...step, afterStep: String(after - 1) } : step;
    }),
  });
  return {
    ...options,
    versions: options.versions.map(moved),
    groups: options.groups.map((group) => ({ ...group, options: group.options.map(moved) })),
  };
}

/**
 * What the nutrition estimate needs from the form, and which form row each
 * line came from; nothing until servings is a whole number from 1 to 50.
 * Rows without a name and amounts that are not positive numbers are left
 * out, so a half-typed row never makes the estimate fail.
 */
export function toEstimateInput(
  values: Pick<RecipeFormValues, "servings" | "ingredients">,
): { input: NutritionEstimateInput; rows: number[] } | undefined {
  const servings = Number(values.servings);
  if (!Number.isInteger(servings) || servings < 1 || servings > 50) {
    return undefined;
  }
  const rows: number[] = [];
  const ingredients: NutritionEstimateInput["ingredients"] = [];
  values.ingredients.forEach((row, index) => {
    const name = row.name.trim();
    const amount = row.quantity.trim();
    const quantity = amount === "" ? undefined : Number(amount);
    if (name === "" || (quantity !== undefined && !(Number.isFinite(quantity) && quantity > 0))) {
      return;
    }
    rows.push(index);
    ingredients.push({
      quantity,
      unit: row.unit.trim() === "" ? undefined : row.unit.trim(),
      name,
      ...linkFieldsOf(row),
    });
  });
  return { input: { servings, ingredients }, rows };
}

/** A line's one link, if any: a recipe link wins, though a row never holds both. */
function linkFieldsOf(
  line: Pick<IngredientRow, "catalogSlug" | "recipeId">,
): Pick<IngredientRow, "catalogSlug" | "recipeId"> {
  if (line.recipeId) {
    return { recipeId: line.recipeId };
  }
  return line.catalogSlug ? { catalogSlug: line.catalogSlug } : {};
}

/** "G", " tbsp", and "Servings" are units the form offers, written loosely; anything else stays as written. */
function metricOrAsWritten(unit: string): string {
  const normalized = unit.trim().toLowerCase();
  return UNITS.includes(normalized) || normalized === SERVINGS || normalized === RECIPE ? normalized : unit;
}

function optionalNumber(value: string): number | undefined {
  const trimmed = value.trim();
  if (trimmed === "") {
    return undefined;
  }
  const parsed = Number(trimmed);
  return Number.isFinite(parsed) ? parsed : undefined;
}

const MAX_TAG_SUGGESTIONS = 8;

/** Known tags matching the tag being typed (after the last comma), minus those already entered. */
export function tagSuggestions(typed: string, known: readonly string[]): string[] {
  const segments = typed.split(",");
  const term = (segments.pop() ?? "").trim().toLowerCase();
  const entered = new Set(segments.map((tag) => tag.trim().toLowerCase()));
  const matches = known.filter((tag) => !entered.has(tag) && tag.includes(term));
  const rank = (tag: string) => (tag.startsWith(term) ? 0 : 1);
  return matches.toSorted((a, b) => rank(a) - rank(b) || a.localeCompare(b)).slice(0, MAX_TAG_SUGGESTIONS);
}

/** The typed tags with the one being typed replaced by `tag`, ready for the next. */
export function withTag(typed: string, tag: string): string {
  const segments = typed.split(",");
  segments.pop();
  return [...segments.map((segment) => segment.trim()), tag].join(", ") + ", ";
}
