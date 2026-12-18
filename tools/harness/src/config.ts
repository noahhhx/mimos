import { resolve } from "node:path";

/**
 * Where things are and how to reach them. Ports and URLs come from the same
 * environment variables (and defaults) as deploy/docker/compose.yml, so an
 * override exported for compose also retargets the harness.
 */

/** The repository root, independent of the caller's working directory. */
export const REPO_ROOT = resolve(import.meta.dirname, "../../..");

export const COMPOSE_FILE = "deploy/docker/compose.yml";
/** Opt-in debug overlay (introduced in step 3); never part of the product stack. */
export const DEBUG_OVERLAY = "deploy/docker/compose.debug.yml";
/** Fakes of third-party services (sources in tools/harness/fakes/); the harness always adds it, as CI's scenarios do. */
export const FAKES_OVERLAY = "deploy/docker/compose.fakes.yml";

/** Evidence lives here (gitignored, dockerignored). */
export const RUNS_DIR = ".harness/runs";

/** Log levels `harness loglevel` changed, with their originals, so `--reset` can restore them. */
export const LOGLEVEL_STATE = ".harness/loglevels.json";

export const REALM = "mimos";

export interface Endpoints {
  api: string;
  /** The API's management port (health, actuator, metrics): loopback-only, never on the public hostname. */
  management: string;
  keycloak: string;
  web: string;
  clientId: string;
}

type Env = Record<string, string | undefined>;

export function endpoints(env: Env = process.env): Endpoints {
  return {
    api: env.API_PUBLIC_URL ?? `http://localhost:${env.API_PORT ?? "8080"}`,
    management: `http://localhost:${env.API_MANAGEMENT_PORT ?? "8082"}`,
    keycloak: env.KEYCLOAK_PUBLIC_URL ?? `http://localhost:${env.KEYCLOAK_PORT ?? "8081"}`,
    web: env.WEB_ORIGIN ?? `http://localhost:${env.WEB_PORT ?? "3000"}`,
    clientId: env.KEYCLOAK_CLIENT_ID ?? "mimos-web",
  };
}

/** Debug ports the overlay publishes on 127.0.0.1 (compose.debug.yml reads the same variables). */
export function debugPorts(env: Env = process.env): { jdwp: number; inspector: number } {
  return { jdwp: Number(env.API_DEBUG_PORT ?? "5005"), inspector: Number(env.WEB_INSPECT_PORT ?? "9229") };
}

/** The stack's database, as compose.yml names it (`psql` runs inside the postgres container). */
export function database(env: Env = process.env): { user: string; name: string } {
  return { user: env.POSTGRES_USER ?? "mimos", name: env.POSTGRES_DB ?? "mimos" };
}

/** Flyway migrations (the API owns the schema); `harness diag` compares them with what is applied. */
export const MIGRATIONS_DIR = "apps/api/src/main/resources/db/migration";

/** The compose project name (`name:` in compose.yml) — images are `<project>-<service>`. */
export function composeProject(env: Env = process.env): string {
  return env.COMPOSE_PROJECT_NAME ?? "mimos";
}

/** Test users shipped in deploy/keycloak/mimos-realm.json (local only — not secrets). */
export const USERS: Readonly<Record<string, string>> = {
  test: "mimos-test",
  test2: "mimos-test",
};

export const DEFAULT_USER = "test";

/** Every account `harness user create` makes has this password, as the realm's test users do (local only). */
export const FRESH_PASSWORD = "mimos-test";

/** What `harness user create` names its accounts, as `ApiIntegrationTestSupport.createUser()` does. */
export const FRESH_USER = /^user-[0-9a-f]{8}$/;

/** The password of a realm test user or of an account `harness user create` made; undefined for any other name. */
export function passwordOf(user: string): string | undefined {
  return USERS[user] ?? (FRESH_USER.test(user) ? FRESH_PASSWORD : undefined);
}

/** Keycloak's master-realm admin, as compose.yml names it (`admin-cli` password grant). */
export function keycloakAdmin(env: Env = process.env): { username: string; password: string } {
  return { username: env.KEYCLOAK_ADMIN_USERNAME ?? "admin", password: env.KEYCLOAK_ADMIN_PASSWORD ?? "admin" };
}

/**
 * Repo paths whose changes make a service's image stale. Narrower than the
 * Dockerfiles' COPY sources where those over-copy (the API image copies all
 * of apps/, but only apps/api affects it); test/config.test.ts checks every
 * path here is actually copied by the service's Dockerfile.
 */
export const BUILD_INPUTS: Readonly<Record<string, { dockerfile: string; paths: readonly string[] }>> = {
  api: {
    dockerfile: "apps/api/Dockerfile",
    paths: ["pom.xml", ".mvn", "contracts", "core", "integrations", "apps/api", "deploy/keycloak/mimos-realm.json"],
  },
  keycloak: {
    dockerfile: "deploy/keycloak/Dockerfile",
    paths: ["deploy/keycloak/themes", "deploy/keycloak/mimos-realm.json", "apps/web/src/fonts"],
  },
  web: {
    dockerfile: "apps/web/Dockerfile",
    paths: ["package.json", "package-lock.json", "contracts", "libraries", "apps/web"],
  },
  "country-week": {
    dockerfile: "plugins/country-week/Dockerfile",
    paths: ["package.json", "package-lock.json", "libraries/plugin-sdk", "plugins/country-week"],
  },
  "intervals-icu-fake": {
    dockerfile: "tools/harness/fakes/intervals-icu/Dockerfile",
    paths: ["tools/harness/fakes/intervals-icu/src"],
  },
  "open-food-facts-fake": {
    dockerfile: "tools/harness/fakes/open-food-facts/Dockerfile",
    paths: ["tools/harness/fakes/open-food-facts/src"],
  },
};
