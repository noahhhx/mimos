"use client";

import Link from "next/link";
import { useEffect, useRef, useState, type Ref } from "react";

import {
  addPlanNote,
  createMealLog,
  deleteMealPlanEntry,
  deletePlanNote,
  getRecipe,
  updateMealPlanEntry,
  updatePlanNote,
  type CatalogIngredient,
  type FuelDay,
  type MealPlan,
  type Person,
  type PlanNote,
  type RecipeDetail,
  type RecipeHistory,
} from "@mimos/api-client";

import type { RecipeHistoryState } from "@/components/plan/use-recipe-history";
import { DayFuel } from "@/components/day-fuel";
import { FoodAmount } from "@/components/food-amount";
import { RecipeChoices } from "@/components/recipe-choices";
import { TrainingSlot } from "@/components/training-slot";
import { apiClient } from "@/lib/api";
import { eatsIt, toggleDiner } from "@/lib/diners";
import { dayLabel, formatServings, knownKcal, mealLabel, weekdayName } from "@/lib/format";
import { NOTE_MAX_LENGTH, noteProblem } from "@/lib/plan-ledger";
import { amountText, entryName, foodLogBody, plannedWhat } from "@/lib/planned-item";
import { agoText } from "@/lib/recipe-history";
import { groupsOf, optionsSearch, pickedIds, plannedOptionIds, withOptions } from "@/lib/recipe-options";

type Entry = MealPlan["entries"][number];

const INSPECTOR_TITLE = "plan-inspector-title";

/**
 * A selected meal's controls: servings or amount, who eats it, Log, and
 * Remove. Mounted once per meal (keyed by its id), so a half-typed share or
 * a "logged" note never carries over to another meal. A recipe with options
 * shows them to pick from (ADR-0045), and each pick is saved at once. In a
 * shared household (ADR-0019) logging a shared meal asks for your share
 * first.
 */
export function EntryInspector({
  entry,
  weekStart,
  members,
  ingredients,
  history,
  today,
  titleRef,
  onChanged,
  onLogged,
  onError,
  onClose,
}: {
  entry: Entry;
  weekStart: string;
  members: Person[];
  ingredients: CatalogIngredient[];
  history: RecipeHistoryState;
  today: string;
  titleRef: Ref<HTMLHeadingElement>;
  onChanged: () => Promise<void>;
  /** A meal was logged, so what was eaten has changed. */
  onLogged: () => Promise<void>;
  onError: (message: string) => void;
  onClose: () => void;
}) {
  // Your share of a shared meal, as typed, while its Log form is open.
  const [share, setShare] = useState<string | null>(null);
  const [logged, setLogged] = useState<string | null>(null);
  const shared = members.length > 1;
  const what = plannedWhat(entry);
  const recipeId = what.kind === "recipe" ? what.recipeId : null;
  // The recipe, once fetched, for its calories and its options; nothing shows while loading or on failure.
  const [recipe, setRecipe] = useState<RecipeDetail | null>(null);
  // The picks just made, until the plan has saved them and the week is read again.
  const [pending, setPending] = useState<string[] | null>(null);
  // Quick picks go one request at a time: the newest picks wanted, sent when the one in flight returns.
  const wanted = useRef<string[] | null>(null);
  const sending = useRef<Promise<void> | null>(null);
  // The picks the plan last saved here; null until one request succeeds, when the entry's own are the saved ones.
  const saved = useRef<string[] | null>(null);
  const groups = recipe ? groupsOf(recipe) : [];
  const entryPicks = recipe ? pickedIds(groups, plannedOptionIds(entry)) : plannedOptionIds(entry);
  const picks = pending ?? entryPicks;
  const kcal = recipe ? knownKcal(withOptions(recipe, picks).nutrition.calories) : null;

  useEffect(() => {
    if (recipeId === null) {
      return;
    }
    let cancelled = false;
    void getRecipe({ client: apiClient, path: { recipeId } }).then((result) => {
      if (!cancelled) {
        setRecipe(result.data ?? null);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [recipeId]);

  const changeOptions = (optionIds: string[]) => {
    setPending(optionIds);
    wanted.current = optionIds;
    sending.current ??= sendPicks().finally(() => {
      sending.current = null;
    });
  };

  // Sends the newest wanted picks until none are left, then reads the week once. A failure drops
  // what was wanted and shows the saved picks again.
  const sendPicks = async () => {
    do {
      while (wanted.current !== null) {
        const optionIds = wanted.current;
        wanted.current = null;
        const result = await updateMealPlanEntry({
          client: apiClient,
          path: { startDate: weekStart, entryId: entry.id },
          body: { optionIds },
        });
        if (result.error) {
          wanted.current = null;
          onError("Could not change the options.");
        } else {
          saved.current = optionIds;
        }
      }
      await onChanged();
    } while (wanted.current !== null);
    setPending(null);
  };

  const changeServings = async (servings: number) => {
    const next = Math.round(servings * 2) / 2;
    if (next < 0.5 || next > 100) {
      return;
    }
    await updateMealPlanEntry({
      client: apiClient,
      path: { startDate: weekStart, entryId: entry.id },
      body: { servings: next },
    });
    await onChanged();
  };

  const changeAmount = async (amount: number) => {
    const result = await updateMealPlanEntry({
      client: apiClient,
      path: { startDate: weekStart, entryId: entry.id },
      body: { servings: amount },
    });
    if (result.error) {
      onError("Could not change that amount.");
    }
    await onChanged();
  };

  const changeDiners = async (memberId: string) => {
    const diners = toggleDiner(
      entry.diners.map((diner) => diner.id),
      memberId,
    );
    if (diners === null) {
      return;
    }
    const result = await updateMealPlanEntry({
      client: apiClient,
      path: { startDate: weekStart, entryId: entry.id },
      body: { diners },
    });
    if (result.error) {
      onError("Could not change who eats that meal.");
      return;
    }
    await onChanged();
  };

  const unplan = async () => {
    await deleteMealPlanEntry({ client: apiClient, path: { startDate: weekStart, entryId: entry.id } });
    onClose();
    await onChanged();
  };

  // A recipe logs as servings of it; a food logs as an ad-hoc meal of its amount, with the nutrition calculated here.
  const logMeal = async (amount: number) => {
    // Only picks the plan has saved are logged: wait for those still on their way.
    await sending.current;
    const loggedPicks = saved.current ?? entryPicks;
    const body =
      what.kind === "recipe"
        ? {
            date: entry.date,
            mealType: entry.mealType,
            recipeId: what.recipeId,
            servings: amount,
            ...(loggedPicks.length > 0 ? { optionIds: loggedPicks } : {}),
          }
        : foodLogBody(entry, ingredients, amount);
    const result = body && (await createMealLog({ client: apiClient, body }));
    if (!result || result.error) {
      onError("Could not log that meal.");
      return;
    }
    setShare(null);
    setLogged(`${entryName(entry)} logged.`);
    await onLogged();
  };

  // A meal eaten alone logs in one tap; a shared one asks for your share first.
  const startLog = () => {
    setLogged(null);
    if (entry.diners.length > 1) {
      setShare(String(entry.yourShare ?? entry.servings));
    } else {
      void logMeal(entry.servings);
    }
  };

  return (
    <section className="inspector" aria-labelledby={INSPECTOR_TITLE}>
      <div className="inspector-head">
        <p className="eyebrow">
          {dayLabel(entry.date)} · {mealLabel(entry.mealType)}
        </p>
        <button type="button" className="button secondary small" onClick={onClose} aria-label="Close details">
          ✕
        </button>
      </div>
      <h2 id={INSPECTOR_TITLE} className="inspector-title" ref={titleRef} tabIndex={-1}>
        {what.kind === "recipe" ? (
          <Link href={`/app/recipes/${what.recipeId}${optionsSearch(picks)}`}>{what.title}</Link>
        ) : (
          what.food.name
        )}
      </h2>
      <p className="muted inspector-kind">{what.kind === "recipe" ? "Recipe" : "Food"}</p>

      <div className="inspector-section">
        <span className="label">{what.kind === "recipe" ? "Servings" : "Amount"}</span>
        {what.kind === "recipe" ? (
          <div className="stepper">
            <button
              type="button"
              className="button secondary small"
              onClick={() => void changeServings(entry.servings - 0.5)}
              aria-label="Fewer servings"
            >
              −
            </button>
            <span>{formatServings(entry.servings)}</span>
            <button
              type="button"
              className="button secondary small"
              onClick={() => void changeServings(entry.servings + 0.5)}
              aria-label="More servings"
            >
              +
            </button>
          </div>
        ) : (
          <FoodAmount name={what.food.name} amount={entry.servings} unit={what.food.unit} onSave={changeAmount} />
        )}
        {kcal !== null && <p className="muted inspector-kind">{kcal} per serving</p>}
      </div>

      {groups.length > 0 && (
        <div className="inspector-section">
          <span className="label">Options</span>
          <RecipeChoices groups={groups} picked={picks} onChange={changeOptions} versionsAs="select" compact />
        </div>
      )}

      {shared && (
        <div className="inspector-section">
          <span className="label">Who eats it</span>
          {/* biome-ignore lint/a11y/useSemanticElements: a <fieldset> has the same group role but brings its own border, padding, and form semantics. */}
          <div className="diners" role="group" aria-label="Who eats it">
            {members.map((member) => {
              const eats = entry.diners.some((diner) => diner.id === member.id);
              const last = eats && entry.diners.length === 1;
              return (
                <button
                  type="button"
                  key={member.id}
                  className={eats ? "button small" : "button secondary small"}
                  aria-pressed={eats}
                  aria-label={member.you ? `${member.displayName} (you)` : member.displayName}
                  title={last ? `${member.displayName} is the only one eating it` : undefined}
                  disabled={last}
                  onClick={() => void changeDiners(member.id)}
                >
                  {member.displayName}
                </button>
              );
            })}
          </div>
        </div>
      )}

      {what.kind === "recipe" && history.status === "ready" && (
        <RecipeHistorySection eaten={history.byRecipe.get(what.recipeId)} today={today} />
      )}

      <div className="inspector-section inspector-actions">
        {eatsIt(entry) &&
          (share !== null ? (
            <form
              className="share"
              aria-label={`Log your share of ${entryName(entry)}`}
              onSubmit={(event) => {
                event.preventDefault();
                void logMeal(Number(share));
              }}
            >
              <label>
                Your share
                <input
                  type="number"
                  min={0.1}
                  max={what.kind === "recipe" ? 100 : 10_000}
                  step={what.kind === "recipe" ? 0.1 : "any"}
                  required
                  value={share}
                  onChange={(event) => setShare(event.target.value)}
                />
              </label>
              <span className="muted">
                of {amountText(entry)} for {entry.diners.length} people
              </span>
              <button className="button small" type="submit">
                Log share
              </button>
              <button className="button secondary small" type="button" onClick={() => setShare(null)}>
                Cancel
              </button>
            </form>
          ) : (
            <button type="button" className="button" onClick={startLog}>
              Log
            </button>
          ))}
        {logged !== null && (
          <p className="ok-text" role="status">
            {logged}
          </p>
        )}
        <button
          type="button"
          className="button danger"
          onClick={() => void unplan()}
          aria-label={`Remove ${entryName(entry)}`}
        >
          Remove from plan
        </button>
      </div>
    </section>
  );
}

/** When the caller last ate a planned recipe. */
function RecipeHistorySection({ eaten, today }: { eaten: RecipeHistory | undefined; today: string }) {
  return (
    <div className="inspector-section">
      <dl className="history-facts">
        <dt>Last eaten</dt>
        <dd>{eaten ? agoText(eaten.lastEaten, today) : "Not logged"}</dd>
      </dl>
    </div>
  );
}

/** A selected day: its training, while targets are on, and its fuel. */
export function DayInspector({
  date,
  today,
  day,
  titleRef,
  onChanged,
  onClose,
}: {
  date: string;
  today: string;
  day: FuelDay | undefined;
  titleRef: Ref<HTMLHeadingElement>;
  onChanged: () => Promise<void>;
  onClose: () => void;
}) {
  return (
    <section className="inspector" aria-labelledby={INSPECTOR_TITLE}>
      <div className="inspector-head">
        <p className="eyebrow">{date === today ? `Today · ${dayLabel(date)}` : dayLabel(date)}</p>
        <button type="button" className="button secondary small" onClick={onClose} aria-label="Close details">
          ✕
        </button>
      </div>
      <h2 id={INSPECTOR_TITLE} className="inspector-title" ref={titleRef} tabIndex={-1}>
        {weekdayName(date)}
      </h2>
      {day?.target && <TrainingSlot date={date} sessions={day.sessions} onChange={onChanged} />}
      <DayFuel date={date} target={day?.target} planned={day?.planned} />
    </section>
  );
}

/**
 * A note's text and days (ADR-0038): a saved note to change or remove, or a
 * new one for the day whose + opened it. Mounted once per note (or per new
 * note's day), so a half-typed note never carries over to another. Saving
 * closes the inspector, and the Notes row shows the result.
 */
export function NoteInspector({
  note,
  date,
  titleRef,
  onChanged,
  onError,
  onClose,
}: {
  note: PlanNote | null;
  date: string;
  titleRef: Ref<HTMLHeadingElement>;
  onChanged: () => Promise<void>;
  onError: (message: string) => void;
  onClose: () => void;
}) {
  const [text, setText] = useState(note?.text ?? "");
  const [from, setFrom] = useState(note?.startDate ?? date);
  const [to, setTo] = useState(note?.endDate ?? date);
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const save = async () => {
    const found = noteProblem(text, from, to);
    setProblem(found);
    if (found !== null) {
      return;
    }
    setBusy(true);
    const body = { text: text.trim(), startDate: from, endDate: to };
    const result = note
      ? await updatePlanNote({ client: apiClient, path: { noteId: note.id }, body })
      : await addPlanNote({ client: apiClient, body });
    setBusy(false);
    if (result.error) {
      onError("Could not save that note.");
      return;
    }
    onClose();
    await onChanged();
  };

  const remove = async () => {
    if (!note) {
      return;
    }
    const result = await deletePlanNote({ client: apiClient, path: { noteId: note.id } });
    if (result.error) {
      onError("Could not remove that note.");
      return;
    }
    onClose();
    await onChanged();
  };

  return (
    <section className="inspector" aria-labelledby={INSPECTOR_TITLE}>
      <div className="inspector-head">
        <p className="eyebrow">{note ? "Note" : "New note"}</p>
        <button type="button" className="button secondary small" onClick={onClose} aria-label="Close details">
          ✕
        </button>
      </div>
      <h2 id={INSPECTOR_TITLE} className="inspector-title" ref={titleRef} tabIndex={-1}>
        {dayLabel(note?.startDate ?? date)}
      </h2>
      <form
        className="inspector-section note-form"
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          void save();
        }}
      >
        <label>
          Note
          <input
            type="text"
            maxLength={NOTE_MAX_LENGTH}
            value={text}
            onChange={(event) => setText(event.target.value)}
          />
        </label>
        <div className="note-dates">
          <label>
            From
            <input type="date" value={from} onChange={(event) => setFrom(event.target.value)} />
          </label>
          <label>
            To
            <input type="date" value={to} min={from} onChange={(event) => setTo(event.target.value)} />
          </label>
        </div>
        {problem !== null && (
          <p className="error-text" role="alert">
            {problem}
          </p>
        )}
        <div className="inspector-actions note-actions">
          <button className="button" type="submit" disabled={busy}>
            Save
          </button>
          {note && (
            <button type="button" className="button danger" aria-label="Remove note" onClick={() => void remove()}>
              Remove
            </button>
          )}
        </div>
      </form>
    </section>
  );
}

/** What the inspector shows with nothing selected: how to use it, and the week in two numbers. */
export function WeekHint({ mine, sessions, targetsOn }: { mine: number; sessions: number; targetsOn: boolean }) {
  return (
    <section className="inspector inspector-hint" aria-label="This week">
      <p className="eyebrow">This week</p>
      <p className="inspector-title">Select a meal or a day</p>
      <dl className="inspector-stats">
        <div>
          <dt>{mine === 1 ? "meal you eat" : "meals you eat"}</dt>
          <dd>{mine}</dd>
        </div>
        {targetsOn && (
          <div>
            <dt>{sessions === 1 ? "training session" : "training sessions"}</dt>
            <dd>{sessions}</dd>
          </div>
        )}
      </dl>
    </section>
  );
}
