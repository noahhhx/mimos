/** Who may create an account here. A paid mode joins later (ADR-0020). */
export type SignupPolicy = "open" | "closed";

/**
 * The browser-facing URLs and settings the web app needs, read from the
 * container's environment at run time (ADR-0012) so one image serves any
 * deployment.
 * The server reads them here; the browser gets them from
 * `/runtime-config.js`, which the root layout loads before any app code.
 */
export type PublicConfig = {
  /** The API as the browser reaches it. */
  apiUrl: string;
  /** The Keycloak realm as the browser reaches it (OIDC issuer). */
  oidcAuthority: string;
  /** The public OIDC client the browser signs in as. */
  oidcClientId: string;
  /** This app's own origin, for OIDC redirects. */
  appUrl: string;
  /** Whether the web offers Create account. Keycloak's realm decides whether registration works. */
  signup: SignupPolicy;
  /**
   * Where the browser and the Android app send their error reports (the
   * operator's SENTRY_DSN). Absent when the operator set none, and then
   * nothing is loaded or sent (ADR-0043).
   */
  sentryDsn?: string;
};

/** The global `/runtime-config.js` sets in the browser. */
export const PUBLIC_CONFIG_GLOBAL = "__MIMOS_CONFIG__";

/** Defaults match the local compose stack. */
export const DEFAULT_PUBLIC_CONFIG: PublicConfig = {
  apiUrl: "http://localhost:8080",
  oidcAuthority: "http://localhost:8081/realms/mimos",
  oidcClientId: "mimos-web",
  appUrl: "http://localhost:3000",
  signup: "open",
};

export function publicConfigFromEnv(env: Record<string, string | undefined>): PublicConfig {
  const sentryDsn = env.SENTRY_DSN?.trim();
  return {
    apiUrl: url(env.MIMOS_API_URL) ?? DEFAULT_PUBLIC_CONFIG.apiUrl,
    oidcAuthority: url(env.MIMOS_OIDC_AUTHORITY) ?? DEFAULT_PUBLIC_CONFIG.oidcAuthority,
    oidcClientId: env.MIMOS_OIDC_CLIENT_ID?.trim() || DEFAULT_PUBLIC_CONFIG.oidcClientId,
    appUrl: url(env.MIMOS_APP_URL) ?? DEFAULT_PUBLIC_CONFIG.appUrl,
    signup: signupPolicy(env.MIMOS_SIGNUP),
    ...(sentryDsn ? { sentryDsn } : {}),
  };
}

/** The body of `/runtime-config.js`. */
export function runtimeConfigScript(config: PublicConfig): string {
  // JSON is valid JavaScript; escaping "<" keeps it inert even if inlined.
  const json = JSON.stringify(config).replace(/</g, "\\u003c");
  return `window.${PUBLIC_CONFIG_GLOBAL} = ${json};\n`;
}

/**
 * Unset or blank means open, and anything but "open" means closed: an
 * operator who writes off, false, or disabled wants it closed, and a Create
 * account that Keycloak then refuses is a dead end.
 */
function signupPolicy(value: string | undefined): SignupPolicy {
  const trimmed = value?.trim().toLowerCase();
  return !trimmed || trimmed === "open" ? "open" : "closed";
}

/** Blank means unset; a trailing slash is dropped so paths join cleanly. */
function url(value: string | undefined): string | undefined {
  const trimmed = value?.trim().replace(/\/+$/, "");
  return trimmed || undefined;
}

/** The body of `/runtime-config.json`, the same values for apps that are not a browser. */
export function runtimeConfigJson(config: PublicConfig): string {
  return JSON.stringify(config);
}
