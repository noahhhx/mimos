"use client";

import { useRouter } from "next/navigation";
import { useEffect, useMemo, useState } from "react";

import {
  addRecipePicture,
  createRecipe,
  deleteRecipePicture,
  getRecipe,
  listIngredients,
  listLibraryRecipes,
  listMyRecipes,
  replaceRecipe,
  type CatalogIngredient,
  type RecipeDetail,
  type RecipeSummary,
} from "@mimos/api-client";

import { BusyLabel } from "@/components/busy-label";
import { Combobox } from "@/components/combobox";
import { type Estimate, IngredientRows } from "@/components/ingredient-rows";
import { PerServing } from "@/components/per-serving";
import { PicturesField } from "@/components/pictures-field";
import { RecipeOptionsForm } from "@/components/recipe-options-form";
import { apiClient } from "@/lib/api";
import { apiCall, problemDetail } from "@/lib/api-call";
import {
  formValuesOf,
  tagSuggestions,
  toEstimateInput,
  toRecipeInput,
  withStepRemoved,
  withTag,
  type RecipeFormValues,
} from "@/lib/recipe-input";
import { draftOf, hasChanges, syncPictures, type PictureApi } from "@/lib/recipe-pictures";

type TextField = Exclude<keyof RecipeFormValues, "ingredients" | "steps" | "nutritionSource" | "options">;

const pictureApi: PictureApi = {
  remove: (recipeId, pictureId) =>
    apiCall(
      () => deleteRecipePicture({ client: apiClient, path: { recipeId, pictureId } }),
      "Could not remove a picture. Save again to retry.",
    ),
  upload: (recipeId, blob) =>
    apiCall(
      () => addRecipePicture({ client: apiClient, path: { recipeId }, body: { file: blob } }),
      "Could not save a picture. Save again to retry.",
    ),
};

/**
 * Create/edit form for personal recipes. Same richness as the library:
 * ingredients, steps, times, tags, and per-serving nutrition, either
 * typed in or calculated from what each ingredient counts as in the
 * shared catalog (ADR-0015), live as the author types, and options, as
 * Versions or Build your own (ADR-0045). It is a real
 * form, so the browser checks each input's constraints and Enter submits.
 * Without `onSaved`, a save navigates to the recipe's page; an editor
 * already on that page passes `onSaved` instead, since navigating to the
 * current URL would leave it in edit mode.
 *
 * Save sends the fields, then the picture changes (ADR-0023). If a picture
 * fails, the form stays open with the rest still to send, now editing the
 * recipe it saved, so saving again never creates the recipe twice.
 */
export function RecipeForm({
  initial,
  onSaved,
  onCancel,
}: {
  initial?: RecipeDetail;
  onSaved?: (recipe: RecipeDetail) => void;
  onCancel?: () => void;
}) {
  const router = useRouter();
  const [values, setValues] = useState<RecipeFormValues>(() => formValuesOf(initial));
  const [pictures, setPictures] = useState(() => draftOf(initial));
  const [savedId, setSavedId] = useState(initial?.id);
  const [errors, setErrors] = useState<string[]>([]);
  const [saving, setSaving] = useState(false);
  const [catalog, setCatalog] = useState<CatalogIngredient[]>([]);
  const [recipes, setRecipes] = useState<RecipeSummary[]>([]);
  const [knownTags, setKnownTags] = useState<string[]>([]);
  const [estimate, setEstimate] = useState<Estimate>();
  const calculated = values.nutritionSource === "INGREDIENTS";
  const sentRows = useMemo(() => (calculated ? toEstimateInput(values)?.rows.length : undefined), [calculated, values]);

  useEffect(() => {
    void listIngredients({ client: apiClient }).then((result) => setCatalog(result.data ?? []));
    // A recipe never offers itself as something it can use.
    void Promise.all([listMyRecipes({ client: apiClient }), listLibraryRecipes({ client: apiClient })]).then(
      ([mine, library]) => {
        setRecipes((mine.data ?? []).filter((recipe) => recipe.id !== initial?.id));
        const all = [...(mine.data ?? []), ...(library.data ?? [])].flatMap((recipe) => recipe.tags);
        setKnownTags([...new Set(all.map((tag) => tag.trim().toLowerCase()).filter(Boolean))].sort());
      },
    );
  }, [initial?.id]);

  const set = (patch: Partial<RecipeFormValues>) => setValues((current) => ({ ...current, ...patch }));
  const field = (name: TextField) => ({
    value: values[name],
    onChange: (e: { target: { value: string } }) => set({ [name]: e.target.value }),
  });

  const save = async () => {
    const checked = toRecipeInput(values);
    if ("errors" in checked) {
      setErrors(checked.errors);
      return;
    }
    setSaving(true);
    setErrors([]);
    const result = savedId
      ? await replaceRecipe({ client: apiClient, path: { recipeId: savedId }, body: checked.input })
      : await createRecipe({ client: apiClient, body: checked.input });
    if (result.error || !result.data) {
      setSaving(false);
      setErrors([problemDetail(result, "Could not save the recipe.")]);
      return;
    }
    let saved = result.data;
    setSavedId(saved.id);
    if (hasChanges(pictures)) {
      const synced = await syncPictures(pictureApi, saved.id, pictures);
      setPictures(synced.draft);
      if (synced.error) {
        // The recipe now has its options with ids, so saving again keeps them, not replaces them.
        set({ options: formValuesOf(saved).options });
        setSaving(false);
        setErrors([synced.error]);
        return;
      }
      const fresh = await getRecipe({ client: apiClient, path: { recipeId: saved.id } });
      saved = fresh.data ?? saved;
    }
    setSaving(false);
    if (onSaved) {
      onSaved(saved);
    } else {
      router.push(`/app/recipes/${saved.id}`);
    }
  };

  return (
    <form
      className="card form recipe-form"
      onSubmit={(e) => {
        e.preventDefault();
        void save();
      }}
    >
      {errors.length > 0 && (
        <div className="card error" role="alert">
          {errors.map((error) => (
            <p key={error}>{error}</p>
          ))}
        </div>
      )}

      <label>
        Title
        <input {...field("title")} required maxLength={200} />
      </label>
      <label>
        Description
        <textarea {...field("description")} rows={2} required maxLength={2000} />
      </label>
      <div className="field-row">
        <label>
          Servings
          <input type="number" min={1} max={50} step={1} {...field("servings")} required />
        </label>
        <label>
          Prep minutes
          <input type="number" min={0} max={1440} step={1} {...field("prepMinutes")} />
        </label>
        <label>
          Cook minutes
          <input type="number" min={0} max={1440} step={1} {...field("cookMinutes")} />
        </label>
      </div>
      <Combobox
        label="Tags (comma-separated)"
        ariaLabel="Tags (comma-separated)"
        value={values.tags}
        placeholder="dinner, vegetarian"
        options={tagSuggestions(values.tags, knownTags)}
        keyOf={(tag) => tag}
        renderOption={(tag) => <span>{tag}</span>}
        onType={(tags) => set({ tags })}
        onChoose={(tag) => set({ tags: withTag(values.tags, tag) })}
      />

      <PicturesField
        recipeId={savedId}
        title={values.title}
        draft={pictures}
        onChange={setPictures}
        disabled={saving}
      />

      <h2>Ingredients</h2>
      <p className="muted">
        Search ingredients or your recipes, or add your own. Measure in grams, millilitres, spoons, or pieces (a recipe
        in servings or whole) to count toward nutrition. Leave the amount blank for salt to taste.
      </p>
      <IngredientRows
        rows={values.ingredients}
        onChange={(ingredients) => set({ ingredients })}
        servings={values.servings}
        calculate={calculated}
        catalog={catalog}
        recipes={recipes}
        onCatalogAdded={(entry) =>
          setCatalog((current) => [...current, entry].sort((a, b) => a.name.localeCompare(b.name)))
        }
        onEstimate={setEstimate}
      />

      <h2>Nutrition per serving</h2>
      <div className="choices" role="radiogroup" aria-label="Nutrition">
        <label>
          <input
            type="radio"
            name="nutritionSource"
            checked={calculated}
            onChange={() => set({ nutritionSource: "INGREDIENTS" })}
          />
          Calculate from ingredients
        </label>
        <label>
          <input
            type="radio"
            name="nutritionSource"
            checked={!calculated}
            onChange={() => set({ nutritionSource: "MANUAL" })}
          />
          Enter it myself
        </label>
      </div>
      {calculated ? (
        <CalculatedNutrition estimate={estimate} sent={sentRows ?? 0} />
      ) : (
        <div className="field-row">
          <label>
            Calories
            <input type="number" min={0} step="any" {...field("calories")} />
          </label>
          <label>
            Protein g
            <input type="number" min={0} step="any" {...field("proteinG")} />
          </label>
          <label>
            Carbs g
            <input type="number" min={0} step="any" {...field("carbsG")} />
          </label>
          <label>
            Fat g
            <input type="number" min={0} step="any" {...field("fatG")} />
          </label>
        </div>
      )}

      <h2>Steps</h2>
      {values.steps.map((step, index) => (
        // biome-ignore lint/suspicious/noArrayIndexKey: steps are plain strings with no id, and the textarea is controlled.
        <div className="field-row step-row" key={index}>
          <label>
            Step {index + 1}
            <textarea
              value={step}
              onChange={(e) => set({ steps: values.steps.map((s, i) => (i === index ? e.target.value : s)) })}
              rows={2}
              maxLength={4000}
            />
          </label>
          <button type="button" className="button secondary" onClick={() => removeStep(index)}>
            Remove
          </button>
        </div>
      ))}
      <button type="button" className="button secondary" onClick={() => set({ steps: [...values.steps, ""] })}>
        + Step
      </button>

      <RecipeOptionsForm
        options={values.options}
        onChange={(options) => set({ options })}
        servings={values.servings}
        stepCount={values.steps.length}
        catalog={catalog}
        recipes={recipes}
        onCatalogAdded={(entry) =>
          setCatalog((current) => [...current, entry].sort((a, b) => a.name.localeCompare(b.name)))
        }
      />

      <p className="actions">
        <button type="submit" className="button" disabled={saving}>
          <BusyLabel busy={saving} working="Saving…" idle={savedId ? "Save" : "Create recipe"} />
        </button>
        {onCancel && (
          <button type="button" className="button secondary" onClick={onCancel} disabled={saving}>
            Cancel
          </button>
        )}
      </p>
    </form>
  );

  function removeStep(index: number) {
    set({ steps: values.steps.filter((_, i) => i !== index), options: withStepRemoved(values.options, index) });
  }
}

function CalculatedNutrition({ estimate, sent }: { estimate: Estimate | undefined; sent: number }) {
  if (estimate === "failed") {
    return <p className="muted">Could not calculate nutrition. It is calculated again on save.</p>;
  }
  const counted = estimate ? [...estimate.statuses.values()].filter((status) => status === "COUNTED").length : 0;
  return (
    <>
      <PerServing nutrition={estimate?.nutrition ?? {}} />
      <p className="muted">
        {counted === 0 ? "Nothing counts yet. Match each ingredient." : `Counting ${counted} of ${sent} ingredients.`}
      </p>
    </>
  );
}
