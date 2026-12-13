import type { FuelTarget, PlanNote, PlannedDayTotal, TrainingSession } from "@mimos/api-client";

import { dayLabel, formatNumber } from "./format.ts";
import { SPORTS } from "./fuel.ts";

/**
 * The plan page's ledger: a table of days by meals whose cells show names
 * only, and an inspector that holds the controls for whatever is selected,
 * a planned meal, a day, or a note (ADR-0038). A note not yet saved is
 * selected as `new-note`, with the day it is for.
 */
export type LedgerSelection =
  | { kind: "entry"; id: string }
  | { kind: "day"; date: string }
  | { kind: "note"; id: string }
  | { kind: "new-note"; date: string }
  | null;

/** Choosing what is already selected closes the inspector; anything else selects it. */
export function toggleSelection(current: LedgerSelection, next: Exclude<LedgerSelection, null>): LedgerSelection {
  return current !== null && selectionKey(current) === selectionKey(next) ? null : next;
}

/** What names a selection: two selections with the same key are the same thing. */
export function selectionKey(selection: Exclude<LedgerSelection, null>): string {
  return "id" in selection ? `${selection.kind}:${selection.id}` : `${selection.kind}:${selection.date}`;
}

/**
 * The selection that still stands after the week reloads or the view
 * changes: a meal or note that is gone, a meal that is hidden, or a day
 * outside the week, is no longer selected. A note not yet saved stands.
 */
export function standingSelection(
  selection: LedgerSelection,
  shownEntryIds: readonly string[],
  days: readonly string[],
  noteIds: readonly string[] = [],
): LedgerSelection {
  switch (selection?.kind) {
    case undefined:
      return null;
    case "entry":
      return shownEntryIds.includes(selection.id) ? selection : null;
    case "note":
      return noteIds.includes(selection.id) ? selection : null;
    case "new-note":
      return selection;
    case "day":
      return days.includes(selection.date) ? selection : null;
  }
}

/** A note laid out in the week's Notes row: the columns it covers, clipped to the week. */
export type NoteChip = {
  note: PlanNote;
  lane: number;
  /** Index of the first day it covers, 0 for a note that began in an earlier week. */
  column: number;
  /** How many days it covers in this week, at least one. */
  span: number;
  startsBefore: boolean;
  endsAfter: boolean;
};

/**
 * Lays the notes that overlap a week out in lanes (ADR-0038). Each note is
 * one chip over the days it covers, clipped to the week. A chip goes in the
 * first lane that is free for all its days, taking notes in start order
 * (ties in the order given), so overlapping notes stack and others share a
 * lane. `addLane[i]` is the first lane with day `i` free, where that day's
 * add button goes; `lanes` is how many rows the Notes row needs to show
 * every chip and every add button (one even with no notes).
 */
export function laneNotes(
  notes: readonly PlanNote[],
  days: readonly string[],
): { chips: NoteChip[]; lanes: number; addLane: number[] } {
  const first = days[0];
  const last = days[days.length - 1];
  const taken: boolean[][] = [];
  const chips: NoteChip[] = [];
  const inWeek =
    first === undefined || last === undefined
      ? []
      : notes.filter((note) => note.startDate <= last && note.endDate >= first);
  const byStart = inWeek
    .map((note, index) => ({ note, index }))
    .sort((a, b) => a.note.startDate.localeCompare(b.note.startDate) || a.index - b.index);
  for (const { note } of byStart) {
    const startsBefore = note.startDate < (first ?? "");
    const endsAfter = note.endDate > (last ?? "");
    const column = startsBefore ? 0 : days.indexOf(note.startDate);
    const end = endsAfter ? days.length - 1 : days.indexOf(note.endDate);
    let row = taken.find((busy) => busy.slice(column, end + 1).every((day) => !day));
    const lane = row ? taken.indexOf(row) : taken.length;
    if (!row) {
      row = days.map(() => false);
      taken.push(row);
    }
    row.fill(true, column, end + 1);
    chips.push({ note, lane, column, span: end - column + 1, startsBefore, endsAfter });
  }
  const addLane = days.map((_, day) => {
    const free = taken.findIndex((row) => !row[day]);
    return free === -1 ? taken.length : free;
  });
  return { chips, lanes: Math.max(1, taken.length, ...addLane.map((lane) => lane + 1)), addLane };
}

/** A ledger column's head: the short weekday and the day of the month, in the user's locale. */
export function dayHead(isoDate: string): { weekday: string; date: number } {
  const day = new Date(`${isoDate}T00:00:00Z`);
  return { weekday: day.toLocaleDateString(undefined, { weekday: "short", timeZone: "UTC" }), date: day.getUTCDate() };
}

/** "Ride 90 min": a session in a ledger cell, without its intensity, kind, or source. */
export function sessionShort(session: Pick<TrainingSession, "sport" | "durationMinutes">): string {
  return `${SPORTS[session.sport]} ${session.durationMinutes} min`;
}

/**
 * A day's planned calories against its fuel target, as a ledger cell shows
 * them: the planned figure big, then "of 3120 kcal" while targets are on, or
 * "kcal" while they are off. A day with no meals has planned nothing yet; a
 * day whose meals' calories are unknown shows a dash, never a zero. `said`
 * is the figure in words, for the cell's accessible name. Information about
 * the day, never a score (ADR-0022).
 */
export function ledgerFuel(
  target: Pick<FuelTarget, "calories"> | undefined,
  planned: Pick<PlannedDayTotal, "meals" | "total"> | undefined,
): { value: string; detail: string | null; said: string } {
  const meals = planned?.meals ?? 0;
  const calories = meals > 0 ? planned?.total.calories : undefined;
  const value = calories == null ? "–" : formatNumber(calories);
  const said = calories != null ? value : meals > 0 ? "calories unknown" : "nothing yet";
  if (target?.calories != null) {
    return { value, detail: `of ${formatNumber(target.calories)} kcal`, said };
  }
  return { value, detail: calories == null ? null : "kcal", said };
}

/** The accessible name of a day's planned cell, which tells one day's from another's. */
export function ledgerFuelLabel(date: string, fuel: { detail: string | null; said: string }): string {
  return `Planned for ${dayLabel(date)}: ${fuel.said}${fuel.detail ? ` ${fuel.detail}` : ""}`;
}

/** The longest note, and the most days a note's end may lie after its start (the API's limits). */
export const NOTE_MAX_LENGTH = 200;
const NOTE_MAX_SPAN_DAYS = 366;

/** Why a note cannot be saved yet, in plain words, or null when it can. */
export function noteProblem(text: string, from: string, to: string): string | null {
  if (text.trim() === "") return "Write a note.";
  if (text.trim().length > NOTE_MAX_LENGTH) return `Keep it to ${NOTE_MAX_LENGTH} characters.`;
  if (from === "" || to === "") return "Pick both dates.";
  if (to < from) return "To is before From.";
  const days = (new Date(`${to}T00:00:00Z`).getTime() - new Date(`${from}T00:00:00Z`).getTime()) / 86_400_000;
  return days > NOTE_MAX_SPAN_DAYS ? "A note can cover at most a year." : null;
}
