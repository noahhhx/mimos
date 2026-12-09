/** Where a shared recipe opens, signed out (ADR-0037). */
export function sharedPath(token: string): string {
  return `/shared/${encodeURIComponent(token)}`;
}

/** Where a sub-recipe of a share opens, still under the share's token. */
export function sharedRecipePath(token: string, recipeId: string): string {
  return `${sharedPath(token)}/recipes/${recipeId}`;
}

/** Where a signed-in visitor imports a share. Under /app, so sign-in can return to it. */
export function importPath(token: string): string {
  return `/app/shared/${encodeURIComponent(token)}`;
}

/** The link to give someone, on this Mimos. */
export function shareLink(appUrl: string, token: string): string {
  return `${appUrl.replace(/\/+$/, "")}${sharedPath(token)}`;
}

/** A request URL with a share token replaced, for logs: the token is the whole credential of its link. */
export function redactShareToken(url: string): string {
  return url.replace(/(\/shared-recipes\/)[^/?#]+/, "$1{token}");
}
