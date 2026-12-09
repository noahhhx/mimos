import { cache } from "react";

import { getSharedRecipe } from "@mimos/api-client";

import { sharedApi } from "./server-api";

/** The share's recipes, read once per request so a page and its metadata share one call. */
export const loadSharedRecipe = cache((token: string) => getSharedRecipe({ client: sharedApi, path: { token } }));
