import { readFileSync } from "node:fs";
import { pathToFileURL } from "node:url";

import { load } from "js-yaml";

type Json = unknown;

const METHODS = ["get", "put", "post", "delete", "options", "head", "patch", "trace"];

function isObject(value: Json): value is Record<string, Json> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

const COMPOSITIONS = ["oneOf", "anyOf", "allOf"];
const NOT_CONTRACT = ["example", "examples"];
const OLDER = "that older servers or clients leave it out (a client must cope without it)";
const OLDER_PATTERN =
  /\b(older|earlier|previous) (servers?|clients?|apps?|versions?|releases?)\b|\bbefore (version|v)\s?\d|\b(servers?|clients?|apps?) (from )?before\b/i;

/** A property a released client never saw must say so, or a caller assumes it is always there. */
function saysOlderVersionsLackIt(schema: Json): boolean {
  return isObject(schema) && typeof schema.description === "string" && OLDER_PATTERN.test(schema.description);
}

const KEEP_OPTIONAL = "keep it optional, and say in its description that older servers or clients leave it out";

function refOf(item: Json): string | undefined {
  return isObject(item) && typeof item.$ref === "string" ? item.$ref : undefined;
}

function parameterKey(item: Json, index: number): string {
  const ref = refOf(item);
  if (ref) return ref;
  return isObject(item) ? `${String(item.name)} in ${String(item.in)}` : `#${index}`;
}

function compositionKeys(items: Json[]): string[] {
  let inline = 0;
  return items.map((item) => refOf(item) ?? `inline #${inline++}`);
}

function keyed(role: string, items: Json[]): string[] {
  return role === "parameters" ? items.map(parameterKey) : compositionKeys(items);
}

function removedMembers(role: string, previous: Json[], next: Json, path: string): string[] {
  const nextItems = Array.isArray(next) ? next : [];
  const nextByKey = new Map(keyed(role, nextItems).map((key, i) => [key, nextItems[i]]));
  const previousKeys = keyed(role, previous);
  const found: string[] = [];
  if (role === "parameters") {
    for (const [key, item] of nextByKey) {
      if (!previousKeys.includes(key) && isObject(item) && item.required === true) {
        found.push(`new required parameter ${key} at ${path}; ${KEEP_OPTIONAL}`);
      }
    }
  }
  previousKeys.forEach((key, i) => {
    if (nextByKey.has(key)) {
      found.push(...removals(previous[i], nextByKey.get(key), `${path}/${key}`));
    } else if (role === "parameters") {
      found.push(`removed parameter ${key} at ${path}`);
    } else {
      found.push(`removed ${role} member ${key} at ${path}`);
    }
  });
  return found;
}

/**
 * A name new to the required list of a schema the last release had, or a
 * parameter or request body that became required. A new client rejects an
 * old server's response without it, and an old client's request omits it.
 */
function newlyRequired(previous: Record<string, Json>, current: Record<string, Json>, path: string): string[] {
  if (Array.isArray(current.required)) {
    const had = Array.isArray(previous.required) ? previous.required : [];
    return current.required
      .filter((name) => typeof name === "string" && !had.includes(name))
      .map((name) => `newly required ${String(name)} at ${path}; ${KEEP_OPTIONAL}`);
  }
  if (current.required !== true || previous.required === true) return [];
  if (typeof previous.in === "string") {
    return [`newly required parameter ${String(previous.name)} in ${previous.in} at ${path}; ${KEEP_OPTIONAL}`];
  }
  if (path.endsWith("/requestBody")) {
    return [`newly required request body at ${path}; ${KEEP_OPTIONAL}`];
  }
  return [];
}

/**
 * What a released client or server could no longer read or call: a removed
 * operation, parameter, response status, schema property, enum value, or
 * oneOf/anyOf/allOf member, a property no longer required, a changed type, or
 * a newly required name, parameter, or request body. Anything the new spec
 * only adds is fine (ADR-0029). A $ref swapped to another schema fails too:
 * the checker cannot tell whether the two are compatible.
 */
export function removals(previous: Json, next: Json, path = "#"): string[] {
  if (Array.isArray(previous)) {
    const current = Array.isArray(next) ? next : [];
    return previous.flatMap((item, index) => removals(item, current[index], `${path}/${index}`));
  }
  if (!isObject(previous)) {
    return [];
  }
  const current = isObject(next) ? next : {};
  const found = newlyRequired(previous, current, path);
  for (const [key, value] of Object.entries(previous)) {
    const here = `${path}/${key}`;
    if (NOT_CONTRACT.includes(key)) {
      continue;
    }
    if (key === "$ref" && typeof value === "string") {
      if (current.$ref !== value) {
        found.push(
          `changed $ref from ${value} to ${String(current.$ref)} at ${path}; add a new optional field instead`,
        );
      }
      continue;
    }
    if (key === "enum" && Array.isArray(value)) {
      const kept = Array.isArray(current.enum) ? current.enum : [];
      for (const option of value) {
        if (!kept.includes(option)) {
          found.push(`removed enum value ${JSON.stringify(option)} at ${path}`);
        }
      }
    } else if (key === "properties" && isObject(value)) {
      const kept = isObject(current.properties) ? current.properties : {};
      for (const [name, schema] of Object.entries(kept)) {
        if (!(name in value) && !saysOlderVersionsLackIt(schema)) {
          found.push(`new property ${name} at ${path} has no description saying ${OLDER}`);
        }
      }
      for (const [name, schema] of Object.entries(value)) {
        if (name in kept) {
          found.push(...removals(schema, kept[name], `${here}/${name}`));
        } else {
          found.push(`removed property ${name} at ${path}`);
        }
      }
    } else if (key === "required" && Array.isArray(value)) {
      const kept = Array.isArray(current.required) ? current.required : [];
      const properties = isObject(current.properties) ? current.properties : {};
      for (const name of value) {
        if (typeof name === "string" && name in properties && !kept.includes(name)) {
          found.push(`removed ${name} from required at ${path}`);
        }
      }
    } else if (key === "type") {
      if (JSON.stringify(value) !== JSON.stringify(current.type)) {
        found.push(`changed type from ${JSON.stringify(value)} to ${JSON.stringify(current.type)} at ${path}`);
      }
    } else if (key === "responses" && isObject(value)) {
      const kept = isObject(current.responses) ? current.responses : {};
      for (const status of Object.keys(value)) {
        if (!(status in kept)) {
          found.push(`removed response ${status} at ${path}`);
        }
      }
      found.push(...removals(value, current.responses, here));
    } else if ((key === "parameters" || COMPOSITIONS.includes(key)) && Array.isArray(value)) {
      found.push(...removedMembers(key, value, current[key], here));
    } else if (key === "paths" && path === "#" && isObject(value)) {
      found.push(...removedOperations(value, isObject(current.paths) ? current.paths : {}));
      found.push(...removals(value, current.paths, here));
    } else {
      found.push(...removals(value, current[key], here));
    }
  }
  return found;
}

function removedOperations(previous: Record<string, Json>, next: Record<string, Json>): string[] {
  const found: string[] = [];
  for (const [route, item] of Object.entries(previous)) {
    if (!isObject(item)) continue;
    const kept = next[route];
    for (const method of METHODS) {
      if (method in item && !(isObject(kept) && method in kept)) {
        found.push(`removed operation ${method.toUpperCase()} ${route}`);
      }
    }
  }
  return found;
}

/**
 * Inlines every `#/components/parameters/*` reference in an operation's
 * parameter list, so a parameter added by $ref is judged like an inline one.
 */
function inlineParameterRefs(spec: Json): Json {
  const shared =
    isObject(spec) && isObject(spec.components) && isObject(spec.components.parameters)
      ? spec.components.parameters
      : {};
  const walk = (value: Json, key: string | undefined, underPaths: boolean): Json => {
    if (Array.isArray(value)) {
      return value.map((item) => {
        const ref = key === "parameters" && underPaths ? refOf(item) : undefined;
        const name = ref?.startsWith("#/components/parameters/")
          ? ref.slice("#/components/parameters/".length)
          : undefined;
        return name !== undefined && name in shared ? shared[name] : walk(item, undefined, underPaths);
      });
    }
    if (!isObject(value)) return value;
    return Object.fromEntries(
      Object.entries(value).map(([k, v]) => [k, walk(v, k, underPaths || (key === undefined && k === "paths"))]),
    );
  };
  return walk(spec, undefined, false);
}

export function removalsBetween(previousYaml: string, nextYaml: string): string[] {
  return [...new Set(removals(inlineParameterRefs(load(previousYaml)), inlineParameterRefs(load(nextYaml))))];
}

/** Operations an agent could not use from their MCP tool alone: no summary or description (ADR-0014). */
export function undocumentedOperations(specYaml: string): string[] {
  const spec = load(specYaml);
  const paths = isObject(spec) && isObject(spec.paths) ? spec.paths : {};
  const found: string[] = [];
  for (const [route, item] of Object.entries(paths)) {
    if (!isObject(item)) continue;
    for (const method of METHODS) {
      const operation = item[method];
      if (!isObject(operation)) continue;
      for (const field of ["summary", "description"]) {
        const text = operation[field];
        if (typeof text !== "string" || text.trim() === "") {
          found.push(`${method.toUpperCase()} ${route} has no ${field}`);
        }
      }
    }
  }
  return found;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [previousFile, nextFile] = process.argv.slice(2);
  if (previousFile === "--lint" && nextFile) {
    const missing = undocumentedOperations(readFileSync(nextFile, "utf8"));
    for (const line of missing) {
      console.error(
        `${line}: an agent reads only these as the MCP tool; state the rules a caller would otherwise guess`,
      );
    }
    if (missing.length > 0) process.exit(1);
    console.log("Every operation has a summary and a description.");
    process.exit(0);
  }
  if (!previousFile || !nextFile) {
    console.error("usage: contract-additive.ts <previous.yaml> <next.yaml> | --lint <spec.yaml>");
    process.exit(2);
  }
  const found = removalsBetween(readFileSync(previousFile, "utf8"), readFileSync(nextFile, "utf8"));
  if (found.length > 0) {
    console.error("The API contract is additive-only; these changes break released apps:");
    for (const line of found) console.error(`  ${line}`);
    process.exit(1);
  }
  console.log("The API contract only adds to the last release.");
}
