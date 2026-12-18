import type { ExhaustiveDataCollection } from "@sentry/browser";

/**
 * What the Sentry SDK may collect (ADR-0043): nothing beyond the error
 * itself. `satisfies` makes an SDK update that adds a category fail the
 * typecheck, so each new one is decided before it is collected.
 */
export const NO_PERSONAL_DATA = {
  userInfo: false,
  cookies: false,
  httpHeaders: false,
  httpBodies: [],
  urlQueryParams: false,
  graphQL: { document: false, variables: false },
  genAI: { inputs: false, outputs: false },
  mcp: { inputs: false, outputs: false },
  databaseQueryData: false,
  queues: false,
  stackFrameVariables: false,
  frameContextLines: 5,
} satisfies ExhaustiveDataCollection;

/**
 * Keeps people and requests out of error reports (ADR-0043). A report names
 * what broke: the stack trace and message. The page's address (it can hold a
 * shared recipe's token), the breadcrumbs leading up to it and who was
 * signed in say more than the operator needs.
 */
export function scrubEvent<
  T extends { request?: unknown; user?: unknown; breadcrumbs?: unknown; transaction?: unknown },
>(event: T): T {
  delete event.request;
  delete event.user;
  delete event.breadcrumbs;
  delete event.transaction;
  return event;
}
