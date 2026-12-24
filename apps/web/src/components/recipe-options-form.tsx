"use client";

import { useEffect, useRef, useState } from "react";

import type { CatalogIngredient, RecipeSummary } from "@mimos/api-client";

import { type Estimate, IngredientRows } from "@/components/ingredient-rows";
import { formatNumber } from "@/lib/format";
import {
  afterStepChoices,
  emptyGroup,
  emptyOption,
  withStyle,
  type GroupValues,
  type OptionStyle,
  type OptionValues,
  type OptionsValues,
} from "@/lib/recipe-input";

const STYLES: { style: OptionStyle; label: string }[] = [
  { style: "NONE", label: "None" },
  { style: "VERSIONS", label: "Versions" },
  { style: "BUILD", label: "Build your own" },
];

type Shared = {
  /** The recipe's servings as typed, which an option's amounts are for. */
  servings: string;
  /** How many step rows the form has, blank ones too, numbered as it labels them: an option's step comes after one. */
  stepCount: number;
  catalog: CatalogIngredient[];
  recipes: RecipeSummary[];
  onCatalogAdded: (entry: CatalogIngredient) => void;
};

/**
 * The recipe form's Options section (ADR-0045): None, Versions (named
 * variants on tabs), or Build your own (groups to pick one or any from).
 * Typed options are kept when the style changes, as `withStyle` says; only
 * the chosen style is saved.
 */
export function RecipeOptionsForm({
  options,
  onChange,
  ...shared
}: { options: OptionsValues; onChange: (options: OptionsValues) => void } & Shared) {
  return (
    <>
      <h2>Options</h2>
      <p className="muted">Versions are named variants. Build your own has groups to pick one or any from.</p>
      <div className="choices" role="radiogroup" aria-label="Options">
        {STYLES.map(({ style, label }) => (
          <label key={style}>
            <input
              type="radio"
              name="optionStyle"
              checked={options.style === style}
              onChange={() => onChange(withStyle(options, style))}
            />
            {label}
          </label>
        ))}
      </div>
      {options.style === "VERSIONS" && (
        <VersionsForm
          versions={options.versions}
          onChange={(versions) => onChange({ ...options, versions })}
          {...shared}
        />
      )}
      {options.style === "BUILD" && (
        <GroupsForm groups={options.groups} onChange={(groups) => onChange({ ...options, groups })} {...shared} />
      )}
    </>
  );
}

function VersionsForm({
  versions,
  onChange,
  ...shared
}: { versions: OptionValues[]; onChange: (versions: OptionValues[]) => void } & Shared) {
  const [selected, setSelected] = useState(0);
  const [adding, setAdding] = useState(false);
  const nameInput = useRef<HTMLInputElement>(null);
  const shown = Math.min(selected, versions.length - 1);

  // A version just added opens with its name ready to type.
  useEffect(() => {
    if (adding) {
      nameInput.current?.focus();
      setAdding(false);
    }
  }, [adding]);

  return (
    <>
      {/* biome-ignore lint/a11y/useSemanticElements: a <fieldset> has the same group role but brings its own border, padding, and form semantics. */}
      <div className="versions" role="group" aria-label="Versions">
        {versions.map((version, index) => (
          <button
            // biome-ignore lint/suspicious/noArrayIndexKey: a version being typed has no id yet, and the tab is its place.
            key={index}
            type="button"
            aria-pressed={index === shown}
            onClick={() => setSelected(index)}
          >
            {version.name.trim() || `Version ${index + 1}`}
          </button>
        ))}
        <button
          type="button"
          onClick={() => {
            onChange([...versions, emptyOption()]);
            setSelected(versions.length);
            setAdding(true);
          }}
        >
          + Version
        </button>
      </div>
      {shown >= 0 && (
        <OptionPanel
          // The panel of another version starts afresh: its own estimate, its own add-ingredient row.
          key={shown}
          option={versions[shown]}
          onChange={(next) => onChange(versions.map((each, i) => (i === shown ? next : each)))}
          onRemove={() => {
            onChange(versions.filter((_, i) => i !== shown));
            setSelected(Math.max(0, shown - 1));
          }}
          scope={`Version ${shown + 1}`}
          nameLabel="Version name"
          nameRef={nameInput}
          {...shared}
        />
      )}
    </>
  );
}

function GroupsForm({
  groups,
  onChange,
  ...shared
}: { groups: GroupValues[]; onChange: (groups: GroupValues[]) => void } & Shared) {
  const change = (index: number, next: GroupValues) => onChange(groups.map((group, i) => (i === index ? next : group)));
  return (
    <>
      {groups.map((group, index) => (
        // biome-ignore lint/suspicious/noArrayIndexKey: a group being typed has no id, and its place is its name for a screen reader.
        // biome-ignore lint/a11y/useSemanticElements: a <fieldset> has the same group role but brings its own border, padding, and form semantics.
        <div className="group-block" role="group" aria-label={`Group ${index + 1}`} key={index}>
          <div className="field-row">
            <label className="wide">
              Group name
              <input
                value={group.name}
                onChange={(e) => change(index, { ...group, name: e.target.value })}
                placeholder="Toppings"
                maxLength={100}
                aria-label={`Group ${index + 1} name`}
              />
            </label>
            <label className="narrow">
              Rule
              <select
                value={group.kind}
                onChange={(e) =>
                  change(index, { ...group, kind: e.target.value === "PICK_ANY" ? "PICK_ANY" : "PICK_ONE" })
                }
                aria-label={`Group ${index + 1} rule`}
              >
                <option value="PICK_ONE">Pick one</option>
                <option value="PICK_ANY">Pick any</option>
              </select>
            </label>
            <button
              type="button"
              className="button secondary"
              onClick={() => onChange(groups.filter((_, i) => i !== index))}
              aria-label={`Remove group ${index + 1}`}
            >
              Remove group
            </button>
          </div>
          {group.options.map((option, at) => (
            <OptionPanel
              // biome-ignore lint/suspicious/noArrayIndexKey: an option being typed has no id yet, and its place is its name for a screen reader.
              key={at}
              option={option}
              onChange={(next) =>
                change(index, { ...group, options: group.options.map((each, i) => (i === at ? next : each)) })
              }
              onRemove={() => change(index, { ...group, options: group.options.filter((_, i) => i !== at) })}
              scope={`Group ${index + 1} option ${at + 1}`}
              nameLabel="Option name"
              {...shared}
            />
          ))}
          <button
            type="button"
            className="button secondary"
            onClick={() => change(index, { ...group, options: [...group.options, emptyOption()] })}
            aria-label={`Add option to group ${index + 1}`}
          >
            + Option
          </button>
        </div>
      ))}
      <button type="button" className="button secondary" onClick={() => onChange([...groups, emptyGroup()])}>
        + Group
      </button>
    </>
  );
}

/**
 * One version or option: its name, ingredient lines (the same rows as the
 * recipe's own), and steps with the step each comes after. It shows what
 * its lines add per serving, calculated whatever the recipe's own nutrition.
 */
function OptionPanel({
  option,
  onChange,
  onRemove,
  scope,
  nameLabel,
  nameRef,
  servings,
  stepCount,
  catalog,
  recipes,
  onCatalogAdded,
}: {
  option: OptionValues;
  onChange: (option: OptionValues) => void;
  onRemove: () => void;
  scope: string;
  nameLabel: string;
  nameRef?: React.Ref<HTMLInputElement>;
} & Shared) {
  const [estimate, setEstimate] = useState<Estimate>();
  const noun = nameLabel.split(" ")[0].toLowerCase();
  const patch = (next: Partial<OptionValues>) => onChange({ ...option, ...next });

  return (
    // biome-ignore lint/a11y/useSemanticElements: a <fieldset> has the same group role but brings its own border, padding, and form semantics.
    <div className="option-block" role="group" aria-label={scope}>
      <div className="field-row">
        <label className="wide">
          {nameLabel}
          <input
            ref={nameRef}
            value={option.name}
            onChange={(e) => patch({ name: e.target.value })}
            maxLength={100}
            aria-label={`${scope} name`}
          />
        </label>
        <button
          type="button"
          className="button secondary"
          onClick={onRemove}
          aria-label={`Remove ${scope.toLowerCase()}`}
        >
          Remove {noun}
        </button>
      </div>

      <h3 className="option-subhead">Ingredients</h3>
      <IngredientRows
        rows={option.ingredients}
        onChange={(ingredients) => patch({ ingredients })}
        servings={servings}
        calculate
        catalog={catalog}
        recipes={recipes}
        onCatalogAdded={onCatalogAdded}
        onEstimate={setEstimate}
        scope={scope}
      />
      <Adds estimate={estimate} />

      <h3 className="option-subhead">Steps</h3>
      {option.steps.map((step, index) => (
        // biome-ignore lint/suspicious/noArrayIndexKey: steps are plain text with no id, and the fields are controlled.
        <div className="field-row step-row" key={index}>
          <label className="wide">
            Step {index + 1}
            <textarea
              value={step.instruction}
              onChange={(e) =>
                patch({
                  steps: option.steps.map((each, i) => (i === index ? { ...each, instruction: e.target.value } : each)),
                })
              }
              rows={2}
              maxLength={4000}
              aria-label={`${scope} step ${index + 1}`}
            />
          </label>
          <label className="narrow">
            After step
            <select
              value={step.afterStep}
              onChange={(e) =>
                patch({
                  steps: option.steps.map((each, i) => (i === index ? { ...each, afterStep: e.target.value } : each)),
                })
              }
              aria-label={`${scope} step ${index + 1} comes after`}
            >
              {afterStepChoices(step.afterStep, stepCount).map((n) => (
                <option key={n} value={n}>
                  {n === "0" ? "0 (start)" : n}
                </option>
              ))}
            </select>
          </label>
          <button
            type="button"
            className="button secondary"
            onClick={() => patch({ steps: option.steps.filter((_, i) => i !== index) })}
            aria-label={`Remove ${scope.toLowerCase()} step ${index + 1}`}
          >
            Remove
          </button>
        </div>
      ))}
      <button
        type="button"
        className="button secondary"
        onClick={() => patch({ steps: [...option.steps, { afterStep: String(stepCount), instruction: "" }] })}
        aria-label={`Add step to ${scope.toLowerCase()}`}
      >
        + Step
      </button>
    </div>
  );
}

/** What an option's lines add per serving, as the estimate has it. */
function Adds({ estimate }: { estimate: Estimate | undefined }) {
  if (estimate === undefined || (estimate !== "failed" && estimate.statuses.size === 0)) {
    return null;
  }
  if (estimate === "failed") {
    return <p className="muted">Could not calculate what it adds.</p>;
  }
  const kcal = estimate.nutrition.calories;
  const counted = [...estimate.statuses.values()].filter((status) => status === "COUNTED").length;
  return (
    <p className="muted option-adds">
      {kcal != null && counted > 0
        ? `Adds ${formatNumber(kcal)} kcal per serving.`
        : "Nothing counts yet. Match each ingredient."}
    </p>
  );
}
