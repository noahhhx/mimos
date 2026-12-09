package io.github.noahhhx.mimos.recipes

import io.ktor.http.encodeURLPathPart

/** The link that opens a shared recipe on the web, as the web's `shareLink` makes it (ADR-0037). */
fun sharedRecipeLink(webOrigin: String, token: String): String =
    "${webOrigin.trimEnd('/')}/shared/${token.encodeURLPathPart()}"
