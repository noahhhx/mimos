"use client";

import Link from "next/link";
import { Fragment, useEffect, useMemo, useState } from "react";

import type { RecipeDetail } from "@mimos/api-client";

import { PerServing } from "@/components/per-serving";
import { Quantity } from "@/components/quantity";
import { RecipeChoices } from "@/components/recipe-choices";
import { Tick } from "@/components/tick";
import { type PictureLoader, RecipePictures } from "@/components/recipe-pictures";
import { SplitPage } from "@/components/split-page";
import { readCookState, recipeHref, writeCookState } from "@/lib/cook-trail";
import { countedName, formatServings, hasNutrition, knownKcal } from "@/lib/format";
import { groupsOf, parseOptionsQuery, pickedIds, withOptions } from "@/lib/recipe-options";
import { scaleQuantity } from "@/lib/scale";

/**
 * A recipe as you cook it, for library and personal recipes alike. The
 * rail holds what you gather (tickable ingredients, nutrition per serving);
 * the main column holds the method, whose steps are ticked off by tapping
 * them: the flour-on-your-hands view. Ticks stay for the browser tab, so
 * leaving the recipe and coming back keeps them, and so do the picked
 * options (ADR-0045), which `?options=` sets to start with. Ticks are kept
 * by the stable keys of lines and steps, so they survive picking another
 * option. An ingredient that is one
 * of your recipes links to it (ADR-0018), carrying `via`, the recipes
 * followed to reach this one, plus this one.
 * Pictures, when it has any, open the main column (ADR-0023).
 * `recipeLink` says where a linked recipe opens (null leaves the name
 * unlinked), and `loadPicture` how an image is fetched: a shared recipe
 * keeps both under its link (ADR-0037).
 * `children` go under the method.
 */
export function RecipeView({
  recipe,
  via = [],
  recipeLink = recipeHref,
  loadPicture,
  children,
}: {
  recipe: RecipeDetail;
  via?: string[];
  recipeLink?: (recipeId: string, via: string[]) => string | null;
  loadPicture?: PictureLoader;
  children?: React.ReactNode;
}) {
  const [doneIngredients, setDoneIngredients] = useState<Set<string>>(new Set());
  const [doneSteps, setDoneSteps] = useState<Set<string>>(new Set());
  const [picked, setPicked] = useState<string[]>([]);
  const [servings, setServings] = useState(recipe.servings);
  const factor = servings / recipe.servings;
  const groups = groupsOf(recipe);
  const view = useMemo(() => withOptions(recipe, picked), [recipe, picked]);

  // Read after mount, not during render: the public page is server-rendered.
  useEffect(() => {
    setServings(recipe.servings);
    try {
      const saved = readCookState(window.sessionStorage, recipe.id);
      const asked = new URLSearchParams(window.location.search).get("options");
      const options = pickedIds(groupsOf(recipe), asked === null ? (saved?.options ?? []) : parseOptionsQuery(asked));
      setPicked(options);
      setDoneIngredients(new Set(saved?.ingredients));
      setDoneSteps(new Set(saved?.steps));
      writeCookState(window.sessionStorage, recipe.id, {
        title: recipe.title,
        ingredients: saved?.ingredients ?? [],
        steps: saved?.steps ?? [],
        options,
      });
    } catch {
      // Storage can be unavailable (private windows, blocked site data); ticks then last as long as the page.
    }
  }, [recipe]);

  const save = (ingredients: Set<string>, steps: Set<string>, options: string[]) => {
    try {
      writeCookState(window.sessionStorage, recipe.id, {
        title: recipe.title,
        ingredients: [...ingredients],
        steps: [...steps],
        options,
      });
    } catch {
      // As above: unsaved ticks still show.
    }
  };

  const flip = (set: Set<string>, key: string) => {
    const next = new Set(set);
    if (next.has(key)) {
      next.delete(key);
    } else {
      next.add(key);
    }
    return next;
  };

  const toggleIngredient = (key: string) => {
    const next = flip(doneIngredients, key);
    setDoneIngredients(next);
    save(next, doneSteps, picked);
  };

  const toggleStep = (key: string) => {
    const next = flip(doneSteps, key);
    setDoneSteps(next);
    save(doneIngredients, next, picked);
  };

  // The link carries the picks too, so a reload or a shared link opens as it is.
  const choose = (next: string[]) => {
    setPicked(next);
    save(doneIngredients, doneSteps, next);
    const rest = new URLSearchParams(window.location.search);
    rest.delete("options");
    const search = [rest.toString(), next.length > 0 ? `options=${next.join(",")}` : ""].filter(Boolean).join("&");
    window.history.replaceState(
      window.history.state,
      "",
      `${window.location.pathname}${search ? `?${search}` : ""}${window.location.hash}`,
    );
  };

  const rail = (
    <>
      <p className="muted recipe-meta">
        Serves {recipe.servings}
        {recipe.prepMinutes != null ? ` · ${recipe.prepMinutes} min prep` : ""}
        {recipe.cookMinutes != null ? ` · ${recipe.cookMinutes} min cook` : ""}
      </p>
      <header className="page-header">
        <h1>{recipe.title}</h1>
        {recipe.tags.length > 0 && (
          <p className="tags">
            {recipe.tags.map((tag) => (
              <span key={tag} className="tag">
                {tag}
              </span>
            ))}
          </p>
        )}
      </header>

      {groups.length > 0 && <RecipeChoices className="in-rail" groups={groups} picked={picked} onChange={choose} />}

      <section>
        <h2>Ingredients</h2>
        <div className="stepper">
          <button
            type="button"
            className="button secondary small"
            onClick={() => setServings(servings - 1)}
            disabled={servings <= 1}
            aria-label="Fewer servings"
          >
            −
          </button>
          <span>{formatServings(servings)}</span>
          <button
            type="button"
            className="button secondary small"
            onClick={() => setServings(servings + 1)}
            disabled={servings >= 50}
            aria-label="More servings"
          >
            +
          </button>
          {servings !== recipe.servings && (
            <button type="button" className="button secondary small" onClick={() => setServings(recipe.servings)}>
              Reset
            </button>
          )}
        </div>
        <ul className="ingredients cook">
          {view.ingredients.map((ingredient, index) => {
            const quantity = scaleQuantity(ingredient.quantity, factor);
            const kcal = knownKcal(view.ingredientNutrition[index]?.calories, factor);
            const linked = ingredient.recipeId ? recipeLink(ingredient.recipeId, [...via, recipe.id]) : null;
            return (
              <Fragment key={ingredient.key}>
                {ingredient.from !== view.ingredients[index - 1]?.from && ingredient.from && (
                  <li className="from-row">
                    <span className="from">{ingredient.from}</span>
                  </li>
                )}
                <li>
                  <Tick checked={doneIngredients.has(ingredient.key)} onChange={() => toggleIngredient(ingredient.key)}>
                    <Quantity quantity={quantity} unit={ingredient.unit} />{" "}
                    {linked ? (
                      <Link href={linked}>{ingredient.name}</Link>
                    ) : (
                      countedName(ingredient.name, quantity, ingredient.unit)
                    )}
                    {ingredient.note ? ` ${ingredient.note}` : ""}
                  </Tick>
                  {kcal && <span className="line-kcal">{kcal}</span>}
                </li>
              </Fragment>
            );
          })}
        </ul>
      </section>

      {hasNutrition(view.nutrition) && (
        <section className="nutrition">
          <h2>Per serving</h2>
          <PerServing nutrition={view.nutrition} />
          {recipe.nutritionSource === "INGREDIENTS" && <p className="muted">Calculated from the ingredients.</p>}
        </section>
      )}
    </>
  );

  return (
    <article className="recipe">
      <SplitPage rail={rail}>
        <RecipePictures recipe={recipe} load={loadPicture} />
        <p className="lede">{recipe.description}</p>
        {groups.length > 0 && <RecipeChoices className="in-main" groups={groups} picked={picked} onChange={choose} />}
        <section>
          <h2>Method</h2>
          <ol className="steps cook">
            {view.steps.map((step) => (
              <li key={step.key} className={stepClass(doneSteps.has(step.key), step.from)}>
                <label>
                  <input
                    type="checkbox"
                    className="visually-hidden"
                    checked={doneSteps.has(step.key)}
                    onChange={() => toggleStep(step.key)}
                  />
                  <span className="tick-text">
                    {step.from && <span className="from">{step.from}</span>}
                    {step.instruction}
                  </span>
                </label>
              </li>
            ))}
          </ol>
        </section>
        {children}
      </SplitPage>
    </article>
  );
}

function stepClass(done: boolean, from: string | undefined): string | undefined {
  return [done && "done", from && "extra"].filter(Boolean).join(" ") || undefined;
}
