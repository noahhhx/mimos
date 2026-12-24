import { useId } from "react";

import type { RecipeOptionGroup } from "@mimos/api-client";

import { formatNumber } from "@/lib/format";
import { addedKcal, groupName, isVersions, pickRule, togglePick } from "@/lib/recipe-options";

/**
 * A recipe's options to pick from (ADR-0045): versions as "Original" and
 * one button each (tabs), or as a select where room is tight, and every
 * other group as tiles under its name and rule, "Pick one" or "Pick any".
 * Pressing a button is a pick: the group's rules are `togglePick`'s, and
 * `onChange` gets the picks that follow. Each button keeps its place in
 * the page as the picks change, so focus stays where it was.
 */
export function RecipeChoices({
  groups,
  picked,
  onChange,
  versionsAs = "tabs",
  compact = false,
  className,
}: {
  groups: readonly RecipeOptionGroup[];
  picked: readonly string[];
  onChange: (picked: string[]) => void;
  versionsAs?: "tabs" | "select";
  /** Without the "Build your own" heading, where the page around already says what these are. */
  compact?: boolean;
  className?: string;
}) {
  const heading = useId();
  const tiled = groups.filter((group) => !isVersions(group));
  return (
    <div className={className ? `recipe-choices ${className}` : "recipe-choices"}>
      {groups
        .filter(isVersions)
        .map((group) =>
          versionsAs === "select" ? (
            <VersionSelect key="versions" group={group} groups={groups} picked={picked} onChange={onChange} />
          ) : (
            <VersionTabs key="versions" group={group} groups={groups} picked={picked} onChange={onChange} />
          ),
        )}
      {tiled.length > 0 && (
        <section aria-labelledby={heading}>
          <h2 id={heading} className={compact ? "visually-hidden" : undefined}>
            Build your own
          </h2>
          {tiled.map((group, index) => (
            <TileGroup
              // biome-ignore lint/suspicious/noArrayIndexKey: groups have no id, and a name may repeat.
              key={index}
              group={group}
              groups={groups}
              picked={picked}
              onChange={onChange}
            />
          ))}
        </section>
      )}
    </div>
  );
}

type GroupProps = {
  group: RecipeOptionGroup;
  groups: readonly RecipeOptionGroup[];
  picked: readonly string[];
  onChange: (picked: string[]) => void;
};

/** The picked version's id, if one is. */
function pickedIn(group: RecipeOptionGroup, picked: readonly string[]): string | undefined {
  return group.options.find((option) => picked.includes(option.id))?.id;
}

/** Original is "nothing picked": picking the picked version again clears it, so that is how Original is chosen. */
function VersionTabs({ group, groups, picked, onChange }: GroupProps) {
  const current = pickedIn(group, picked);
  const toggle = (id: string) => onChange(togglePick(groups, picked, id));
  return (
    // biome-ignore lint/a11y/useSemanticElements: a <fieldset> has the same group role but brings its own border, padding, and form semantics.
    <div className="versions" role="group" aria-label="Versions">
      <button type="button" aria-pressed={current === undefined} onClick={() => current && toggle(current)}>
        Original
      </button>
      {group.options.map((option) => (
        <button
          type="button"
          key={option.id}
          aria-pressed={current === option.id}
          onClick={() => current !== option.id && toggle(option.id)}
        >
          {option.name}
        </button>
      ))}
    </div>
  );
}

function VersionSelect({ group, groups, picked, onChange }: GroupProps) {
  const current = pickedIn(group, picked);
  const id = useId();
  return (
    <div className="version-select">
      <label htmlFor={id}>Version</label>
      <select
        id={id}
        value={current ?? ""}
        onChange={(event) => {
          // Original is "" and clears the picked version, which is picking it again.
          const chosen = event.target.value || current;
          if (chosen) {
            onChange(togglePick(groups, picked, chosen));
          }
        }}
      >
        <option value="">Original</option>
        {group.options.map((option) => (
          <option key={option.id} value={option.id}>
            {option.name}
          </option>
        ))}
      </select>
    </div>
  );
}

function TileGroup({ group, groups, picked, onChange }: GroupProps) {
  const name = useId();
  return (
    // biome-ignore lint/a11y/useSemanticElements: a <fieldset> has the same group role but brings its own border, padding, and form semantics.
    <div className="choice-group" role="group" aria-labelledby={name}>
      <div className="choice-head">
        <h3 id={name}>{groupName(group)}</h3>
        <span className="muted">{pickRule(group)}</span>
      </div>
      <div className="tiles">
        {group.options.map((option) => {
          const kcal = addedKcal(option);
          return (
            <button
              type="button"
              key={option.id}
              className="tile"
              aria-pressed={picked.includes(option.id)}
              onClick={() => onChange(togglePick(groups, picked, option.id))}
            >
              <span className="tile-name">{option.name}</span>
              {kcal != null && <span className="tile-kcal">+{formatNumber(kcal)} kcal</span>}
            </button>
          );
        })}
      </div>
    </div>
  );
}
