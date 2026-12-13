import { useState } from "react";

import {
  createIngredient,
  replaceIngredient,
  type CatalogIngredient,
  type Nutrition,
  type NutritionBasis,
} from "@mimos/api-client";

import { BusyLabel } from "@/components/busy-label";
import { apiClient } from "@/lib/api";

const BASES: { value: NutritionBasis; label: string }[] = [
  { value: "PER_100_G", label: "100 g" },
  { value: "PER_100_ML", label: "100 ml" },
  { value: "PER_PIECE", label: "One piece" },
];

const FIELDS = [
  { key: "calories", label: "Calories" },
  { key: "proteinG", label: "Protein g" },
  { key: "carbsG", label: "Carbs g" },
  { key: "fatG", label: "Fat g" },
] as const;

type Values = Record<(typeof FIELDS)[number]["key"], string>;

/**
 * Adds an ingredient of the user's own (ADR-0016) from inside the recipe
 * form: its name, what its nutrition is for, and the four values from its
 * label, optionally started from what is already known (a scanned product
 * that lacks a value). It sits inside the recipe's form, so Enter saves the ingredient
 * rather than submitting the recipe. With `existing`, it changes that
 * ingredient instead (its slug stays).
 */
export function NewIngredient({
  initialName,
  initialBasis,
  initialNutrition,
  existing,
  onCreated,
  onCancel,
}: {
  initialName: string;
  initialBasis: NutritionBasis;
  initialNutrition?: Nutrition;
  existing?: CatalogIngredient;
  onCreated: (entry: CatalogIngredient) => void;
  onCancel: () => void;
}) {
  const [name, setName] = useState(initialName);
  const [basis, setBasis] = useState<NutritionBasis>(initialBasis);
  const [values, setValues] = useState<Values>({
    calories: initialNutrition?.calories?.toString() ?? "",
    proteinG: initialNutrition?.proteinG?.toString() ?? "",
    carbsG: initialNutrition?.carbsG?.toString() ?? "",
    fatG: initialNutrition?.fatG?.toString() ?? "",
  });
  const [error, setError] = useState<string>();
  const [saving, setSaving] = useState(false);

  const save = async () => {
    const numbers = Object.fromEntries(FIELDS.map(({ key }) => [key, Number(values[key])]));
    if (name.trim() === "") {
      setError("Give the ingredient a name.");
      return;
    }
    if (FIELDS.some(({ key }) => values[key].trim() === "" || !(numbers[key] >= 0))) {
      setError("Fill in all four values. Use 0 for none.");
      return;
    }
    setSaving(true);
    const body = { name: name.trim(), basis, nutrition: numbers };
    const result = existing
      ? await replaceIngredient({ client: apiClient, path: { ingredientSlug: existing.slug }, body })
      : await createIngredient({ client: apiClient, body });
    setSaving(false);
    if (!result.data) {
      setError((result.error as { detail?: string } | undefined)?.detail ?? "Could not save the ingredient.");
      return;
    }
    onCreated(result.data);
  };

  return (
    // biome-ignore lint/a11y/useSemanticElements: a <fieldset> has the same group role but brings its own border, padding, and form semantics.
    <div
      className="new-ingredient"
      role="group"
      aria-label={existing ? "Edit ingredient" : "New ingredient"}
      onKeyDown={(e) => {
        if (e.key === "Enter" && e.target instanceof HTMLInputElement) {
          e.preventDefault();
          void save();
        } else if (e.key === "Escape") {
          onCancel();
        }
      }}
    >
      <p className="muted">Copy nutrition from the label. Your household can see it.</p>
      {error && (
        <p className="error-text" role="alert">
          {error}
        </p>
      )}
      <div className="field-row">
        <label>
          Name
          <input
            value={name}
            onChange={(e) => setName(e.target.value)}
            maxLength={100}
            // biome-ignore lint/a11y/noAutofocus: the panel opens on the person's click, and its first field is where they type next.
            autoFocus
          />
        </label>
        <label>
          Nutrition per
          <select value={basis} onChange={(e) => setBasis(e.target.value as NutritionBasis)}>
            {BASES.map(({ value, label }) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </label>
      </div>
      <div className="field-row">
        {FIELDS.map(({ key, label }) => (
          <label key={key}>
            {label}
            <input
              type="number"
              min={0}
              step="any"
              value={values[key]}
              onChange={(e) => setValues((current) => ({ ...current, [key]: e.target.value }))}
            />
          </label>
        ))}
      </div>
      <p className="actions">
        <button type="button" className="button" onClick={() => void save()} disabled={saving}>
          <BusyLabel busy={saving} working="Saving…" idle={existing ? "Save changes" : "Save ingredient"} />
        </button>
        <button type="button" className="button secondary" onClick={onCancel} disabled={saving}>
          Cancel
        </button>
      </p>
    </div>
  );
}
