import { sentryDsn } from "./config";
import { NO_PERSONAL_DATA, scrubEvent } from "./error-scrub";

type BrowserSdk = typeof import("@sentry/browser");

let sdk: Promise<BrowserSdk | undefined> | undefined;

/**
 * Starts the Sentry SDK the first time it is needed, and never when the
 * operator published no address (ADR-0043): then no code loads and nothing
 * is sent. Only errors, no personal data and no tracing.
 */
function load(): Promise<BrowserSdk | undefined> | undefined {
  if (!sentryDsn) return undefined;
  sdk ??= import("@sentry/browser").then(
    (loaded) => {
      loaded.init({
        dsn: sentryDsn,
        dataCollection: NO_PERSONAL_DATA,
        defaultIntegrations: false,
        integrations: [
          loaded.globalHandlersIntegration(),
          loaded.browserApiErrorsIntegration(),
          loaded.linkedErrorsIntegration(),
          loaded.dedupeIntegration(),
          loaded.eventFiltersIntegration(),
          loaded.functionToStringIntegration(),
        ],
        beforeSend: scrubEvent,
      });
      return loaded;
    },
    () => undefined,
  );
  return sdk;
}

/** Catches errors nothing else handles, from the first page on. */
export function startErrorReporting(): void {
  void load();
}

export function reportError(error: unknown): void {
  void load()?.then((loaded) => loaded?.captureException(error));
}
