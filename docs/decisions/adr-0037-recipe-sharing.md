# ADR-0037: Recipe sharing

- Status: Accepted
- Date: 2026-12-09

## Context

People want to send a recipe to a friend. The friend may have no account,
so the link has to open without signing in. Many recipes use other recipes
as ingredients (ADR-0018), and a shared recipe is useless if its
sub-recipes are hidden. A friend who does have an account wants their own
copy, to edit, plan, and shop from. Today personal recipes are never served
signed-out (ADR-0005), and the only copy path is the account import.

## Decision

- **A share is a link to the live recipe, one per recipe.** `recipe_share`
  (`V25__recipe_shares.sql`): `recipe_id` primary key referencing `recipe`
  with `on delete cascade`, `token text not null unique`, `created_at`. The
  token is 32 random bytes from `SecureRandom`, base64url without padding.
  It is stored as is, unlike invite tokens (ADR-0019), because the owner
  must be able to copy the link again and a share grants reading only.
  Edits show on the next view. Deleting the share or the recipe ends the
  link at once. The `Recipe` record and the export format do not change: a
  token is specific to one instance and is not exported.
- **Only personal recipes are shared.** Library recipes already have public
  pages. Sharing one is a 403, like rating one (ADR-0035).
- **A share covers its sub-recipes.** The public view walks
  `linked_recipe_id` from the shared recipe, with a visited set, and
  includes every recipe it reaches that belongs to the same household, in a
  recursive query whose union drops repeats. A household recipe links only
  its own recipes (ADR-0018), so the walk follows no other link; one that
  got in anyway is neither read nor copied. A sub-recipe is readable only through a share of a recipe that
  uses it.
- **Owner API, all MCP tools.** `PUT /api/v1/recipes/{recipeId}/share`
  (`shareRecipe`) creates the share or returns the existing one and answers
  `RecipeShare {token, createdAt}`, so repeating it is harmless.
  `GET` on the same path (`getRecipeShare`) returns 404 when the recipe is
  not shared. `DELETE` (`unshareRecipe`) answers 204, including when the
  recipe was not shared. Any household member may share or unshare. A
  recipe the caller's household does not own is a 404, and a library recipe
  is a 403.
- **Public read.** `GET /api/v1/public/shared-recipes/{token}`
  (`getSharedRecipe`, `x-mcp: false`) answers
  `SharedRecipe {recipe: RecipeDetail, subRecipes: RecipeDetail[]}`.
  Household opinions are left out: `rating` is absent. An unknown or revoked
  token is a 404. Pictures are served at
  `GET /api/v1/public/shared-recipes/{token}/recipes/{recipeId}/pictures/{pictureId}`
  (`getSharedRecipePicture`, `x-mcp: false`), which returns 404 for any
  recipe outside the share.
- **Import copies, it does not link.** `POST /api/v1/shared-recipes/{token}/import`
  (`importSharedRecipe`, an MCP tool) answers 201 with the new copy's
  `RecipeDetail`. It copies the shared recipe and every sub-recipe it reaches
  into the caller's household. Each copy gets a new id and no slug, and the
  sub-recipe links point to the new copies. A link to a recipe that was not
  copied is cleared. The import copies the household catalog ingredients the
  recipes name (ADR-0016) and leaves shared catalog slugs unchanged, except
  when the caller's household is the sharer's: those ingredients are already
  theirs, so none is copied. It copies pictures, steps, tags, and nutrition. It does not
  copy the rating or the tabs. Each import makes a new copy. Importing your
  own household's recipe is allowed and makes a duplicate.
- **Web.** The owner's recipe page has a Share control that creates the
  link, copies it, and stops sharing. `/shared/[token]` is a signed-out page
  that renders the recipe with `RecipeView`. Its sub-recipe links go to
  `/shared/[token]/recipes/[recipeId]`, not to `/app/recipes/<id>`. Both
  pages are rendered per request and marked `noindex`, because links are
  private and revocation is immediate. The page's Import button goes to
  `/app/shared/[token]`, which asks a signed-out visitor to sign in or create
  an account (`returnTo` stays under `/app`). It then previews the recipe,
  imports on click, and opens the copy.
- **Android app.** A personal recipe's page can share through the system
  share sheet (`shareRecipe`), show whether it is shared (`getRecipeShare`),
  and stop sharing (`unshareRecipe`). `getSharedRecipe` and
  `importSharedRecipe` are web-only by design (`WEB_ONLY_BY_DESIGN`). A
  share link is a web URL, so the app neither reads a shared recipe nor
  imports it; the person imports through the link, and the copy then appears
  in the app.

## Consequences

- Anyone with the link can read the recipe and its sub-recipes, but
  nothing else from the household.
- Import creates a copy every time it runs. A second click makes a second
  copy. The web button disables itself while the request runs.
- Opening share links in the Android app (a deep link like the household
  invite's) is not built.
