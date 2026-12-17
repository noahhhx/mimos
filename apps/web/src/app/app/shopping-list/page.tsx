"use client";

import Link from "next/link";
import { useCallback, useEffect, useState, type FormEvent } from "react";

import {
  addShoppingListItem,
  editShoppingListItem,
  generateShoppingList,
  getShoppingList,
  removeShoppingListItem,
  restoreShoppingListItem,
  updateShoppingListItem,
  type ShoppingList,
  type ShoppingListItem,
} from "@mimos/api-client";

import { BusyLabel } from "@/components/busy-label";
import { useAuth } from "@/components/auth-provider";
import { PageHeader } from "@/components/page-header";
import { SignInPrompt } from "@/components/sign-in-prompt";
import { apiClient } from "@/lib/api";
import { Quantity } from "@/components/quantity";
import { Tick } from "@/components/tick";
import { addDays, countedName, dayLabel, mondayOf, whenText } from "@/lib/format";
import {
  ADD_ITEM_UNITS,
  basketView,
  fieldsOf,
  itemInput,
  plannedItemInput,
  unitChoices,
  type AddItemFields,
} from "@/lib/shopping";

const NO_FIELDS: AddItemFields = { name: "", quantity: "", unit: "" };

/**
 * The week's shopping list, grouped by aisle and checkable with one thumb
 * in the store, with what's still to buy on top. Regenerating keeps what
 * you've already ticked off, anything you added by hand (ADR-0027), and
 * what you changed or removed (ADR-0042).
 */
export default function ShoppingListPage() {
  const { user } = useAuth();
  const [weekStart, setWeekStart] = useState(() => mondayOf(new Date()));
  const [list, setList] = useState<ShoppingList | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [neverGenerated, setNeverGenerated] = useState(false);
  const [generating, setGenerating] = useState(false);
  const [fields, setFields] = useState<AddItemFields>(NO_FIELDS);
  const [adding, setAdding] = useState(false);
  const [editing, setEditing] = useState<{ id: string; fields: AddItemFields; error?: string } | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    // Honor ?week= from the plan page's cross-link. Read from the URL in an
    // effect (not useSearchParams) so the page stays statically prerendered.
    const week = new URLSearchParams(window.location.search).get("week");
    if (week && /^\d{4}-\d{2}-\d{2}$/.test(week)) {
      setWeekStart(mondayOf(new Date(`${week}T00:00:00`)));
    }
  }, []);

  const reload = useCallback(async () => {
    setNeverGenerated(false);
    const result = await getShoppingList({ client: apiClient, path: { startDate: weekStart } });
    if (result.error) {
      if (result.response?.status === 404) {
        setNeverGenerated(true);
        setList(null);
        return;
      }
      setError("Could not load the shopping list.");
      return;
    }
    setError(null);
    setList(result.data ?? null);
  }, [weekStart]);

  useEffect(() => {
    if (user) {
      void reload();
    }
  }, [user, reload]);

  if (!user) {
    return (
      <>
        <PageHeader title="Shopping list" />
        <SignInPrompt>Sign in to use Mimos.</SignInPrompt>
      </>
    );
  }

  const generate = async () => {
    setGenerating(true);
    const result = await generateShoppingList({ client: apiClient, path: { startDate: weekStart } });
    setGenerating(false);
    if (result.error) {
      setError("Could not generate the shopping list.");
      return;
    }
    setError(null);
    setList(result.data ?? null);
  };

  const toggle = async (itemId: string, checked: boolean) => {
    // Optimistic: the store is not the place for spinners.
    setList((current) =>
      current
        ? {
            ...current,
            items: current.items.map((item) => (item.id === itemId ? { ...item, checked } : item)),
          }
        : current,
    );
    const result = await updateShoppingListItem({
      client: apiClient,
      path: { startDate: weekStart, itemId },
      body: { checked },
    });
    if (result.error) {
      setError("Could not update the item. Refreshing.");
      await reload();
    }
  };

  const add = async (event: FormEvent) => {
    event.preventDefault();
    const parsed = itemInput(fields);
    if ("error" in parsed) {
      setError(parsed.error);
      return;
    }
    setAdding(true);
    const result = await addShoppingListItem({
      client: apiClient,
      path: { startDate: weekStart },
      body: parsed.input,
    });
    setAdding(false);
    if (result.error) {
      setError("Could not add the item.");
      return;
    }
    setError(null);
    setFields(NO_FIELDS);
    // A week with no list gets one from its plan first, so load the whole list again.
    await reload();
  };

  const save = async (item: ShoppingListItem, event: FormEvent) => {
    event.preventDefault();
    if (!editing) {
      return;
    }
    const parsed = item.added
      ? itemInput(editing.fields, unitChoices(item.unit))
      : plannedItemInput(item, editing.fields.quantity);
    if ("error" in parsed) {
      // Shown on the row being edited, which may be far down the list.
      setEditing({ ...editing, error: parsed.error });
      return;
    }
    setSaving(true);
    const result = await editShoppingListItem({
      client: apiClient,
      path: { startDate: weekStart, itemId: item.id },
      body: parsed.input,
    });
    setSaving(false);
    setEditing(null);
    const changed = result.data;
    if (result.error || !changed) {
      setError("Could not change the item. Refreshing.");
      await reload();
      return;
    }
    setError(null);
    setList((current) =>
      current ? { ...current, items: current.items.map((each) => (each.id === item.id ? changed : each)) } : current,
    );
  };

  const remove = async (item: ShoppingListItem) => {
    setEditing((current) => (current?.id === item.id ? null : current));
    // A planned item can be put back, so it moves to Removed; an added one is gone.
    setList((current) =>
      current
        ? {
            ...current,
            items: current.items.filter((each) => each.id !== item.id),
            removedItems: item.added ? current.removedItems : [...(current.removedItems ?? []), item],
          }
        : current,
    );
    const result = await removeShoppingListItem({
      client: apiClient,
      path: { startDate: weekStart, itemId: item.id },
    });
    if (result.error) {
      setError("Could not remove the item. Refreshing.");
      await reload();
    }
  };

  const putBack = async (itemId: string) => {
    const result = await restoreShoppingListItem({ client: apiClient, path: { startDate: weekStart, itemId } });
    const restored = result.data;
    if (result.error || !restored) {
      setError("Could not put the item back. Refreshing.");
      await reload();
      return;
    }
    setError(null);
    setList((current) =>
      current
        ? {
            ...current,
            items: [...current.items, restored],
            removedItems: (current.removedItems ?? []).filter((item) => item.id !== itemId),
          }
        : current,
    );
  };

  const { aisles, basket } = basketView(list?.items ?? []);
  const sections = basket.length > 0 ? [...aisles, { category: "In the basket", items: basket }] : aisles;
  const removedItems = list?.removedItems ?? [];

  return (
    <>
      <PageHeader
        eyebrow={`Week of ${dayLabel(weekStart)}`}
        title="Shopping list"
        actions={
          <>
            <button type="button" className="button secondary" onClick={() => setWeekStart(addDays(weekStart, -7))}>
              ← Previous
            </button>
            <button type="button" className="button secondary" onClick={() => setWeekStart(mondayOf(new Date()))}>
              This week
            </button>
            <button type="button" className="button secondary" onClick={() => setWeekStart(addDays(weekStart, 7))}>
              Next →
            </button>
            <Link className="button secondary" href={`/app/plan?week=${weekStart}`}>
              Plan
            </Link>
          </>
        }
      />

      <p className="generate">
        <button type="button" className="button" onClick={() => void generate()} disabled={generating}>
          <BusyLabel busy={generating} working="Generating…" idle={neverGenerated ? "Generate" : "Regenerate"} />
        </button>
      </p>
      <p className="muted">
        {neverGenerated
          ? "No list yet."
          : list
            ? `Generated ${whenText(list.generatedAt)}. Regenerating keeps your ticks and changes.`
            : ""}
      </p>

      {error && (
        <div className="card error" role="alert">
          <p>{error}</p>
        </div>
      )}

      <form className="add-item" onSubmit={(event) => void add(event)}>
        <h2>Add an item</h2>
        <div className="field-row">
          <label className="add-item-name">
            Item
            <input
              type="text"
              maxLength={200}
              value={fields.name}
              onChange={(e) => setFields({ ...fields, name: e.target.value })}
            />
          </label>
          <label className="add-item-amount">
            Amount
            <input
              type="number"
              min={0}
              step="any"
              value={fields.quantity}
              onChange={(e) => setFields({ ...fields, quantity: e.target.value })}
            />
          </label>
          <label className="add-item-unit">
            Unit
            <select value={fields.unit} onChange={(e) => setFields({ ...fields, unit: e.target.value })}>
              {ADD_ITEM_UNITS.map((unit) => (
                <option key={unit} value={unit}>
                  {unit || "pieces"}
                </option>
              ))}
            </select>
          </label>
          <button className="button" type="submit" disabled={adding}>
            <BusyLabel busy={adding} working="Adding…" idle="Add" />
          </button>
        </div>
      </form>

      {list && list.items.length === 0 && (
        <div className="card">
          <p>Nothing to buy. Plan some meals, or add an item.</p>
        </div>
      )}

      {sections.map(({ category, items }) => (
        <section key={category} className="aisle">
          <h2>{category}</h2>
          <ul className="shopping-items">
            {items.map((item) =>
              editing?.id === item.id ? (
                <li key={item.id} className="editing">
                  <form className="edit-item" onSubmit={(event) => void save(item, event)}>
                    {item.added ? (
                      <input
                        type="text"
                        aria-label="Item"
                        className="edit-item-name"
                        maxLength={200}
                        value={editing.fields.name}
                        onChange={(e) =>
                          setEditing({ ...editing, fields: { ...editing.fields, name: e.target.value } })
                        }
                      />
                    ) : (
                      <span className="edit-item-name">{item.name}</span>
                    )}
                    <input
                      type="number"
                      aria-label="Amount"
                      className="edit-item-amount"
                      min={0}
                      step="any"
                      value={editing.fields.quantity}
                      onChange={(e) =>
                        setEditing({ ...editing, fields: { ...editing.fields, quantity: e.target.value } })
                      }
                    />
                    {item.added ? (
                      <select
                        aria-label="Unit"
                        className="edit-item-unit"
                        value={editing.fields.unit}
                        onChange={(e) =>
                          setEditing({ ...editing, fields: { ...editing.fields, unit: e.target.value } })
                        }
                      >
                        {unitChoices(item.unit).map((unit) => (
                          <option key={unit} value={unit}>
                            {unit || "pieces"}
                          </option>
                        ))}
                      </select>
                    ) : (
                      item.unit && <span>{item.unit}</span>
                    )}
                    <button type="submit" className="button small" disabled={saving}>
                      <BusyLabel busy={saving} working="Saving…" idle="Save" />
                    </button>
                    <button type="button" className="button secondary small" onClick={() => setEditing(null)}>
                      Cancel
                    </button>
                    {editing.error && (
                      <p className="error-text edit-item-error" role="alert">
                        {editing.error}
                      </p>
                    )}
                  </form>
                </li>
              ) : (
                <li key={item.id}>
                  <Tick checked={item.checked} onChange={(checked) => void toggle(item.id, checked)}>
                    <Quantity quantity={item.quantity} unit={item.unit} />{" "}
                    {countedName(item.name, item.quantity, item.unit)}
                  </Tick>
                  {item.added && <span className="tag">Added</span>}
                  {item.edited && <span className="tag">Changed</span>}
                  <span className="item-actions">
                    <button
                      type="button"
                      className="button secondary small"
                      aria-label={`Edit ${item.name}`}
                      onClick={() => setEditing({ id: item.id, fields: fieldsOf(item) })}
                    >
                      Edit
                    </button>
                    <button
                      type="button"
                      className="button secondary small"
                      aria-label={`Remove ${item.name}`}
                      onClick={() => void remove(item)}
                    >
                      Remove
                    </button>
                  </span>
                </li>
              ),
            )}
          </ul>
        </section>
      ))}

      {removedItems.length > 0 && (
        <section className="aisle removed-items">
          <h2>Removed</h2>
          <ul className="shopping-items">
            {removedItems.map((item) => (
              <li key={item.id}>
                <span>
                  <Quantity quantity={item.quantity} unit={item.unit} />{" "}
                  {countedName(item.name, item.quantity, item.unit)}
                </span>
                <span className="item-actions">
                  <button
                    type="button"
                    className="button secondary small"
                    aria-label={`Put back ${item.name}`}
                    onClick={() => void putBack(item.id)}
                  >
                    Put back
                  </button>
                </span>
              </li>
            ))}
          </ul>
        </section>
      )}
    </>
  );
}
