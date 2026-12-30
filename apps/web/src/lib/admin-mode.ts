import { useSyncExternalStore } from "react";

const KEY = "mimos.admin-mode";

/** Admin mode is on unless the stored value is "off". */
export function parseAdminMode(value: string | null | undefined): boolean {
  return value !== "off";
}

const listeners = new Set<() => void>();
// The choice while storage refuses it, so it still applies until a reload.
let unsaved: boolean | null = null;

function read(): boolean {
  if (unsaved !== null) {
    return unsaved;
  }
  try {
    return parseAdminMode(window.localStorage.getItem(KEY));
  } catch {
    return true;
  }
}

export function setAdminMode(on: boolean): void {
  try {
    window.localStorage.setItem(KEY, on ? "on" : "off");
    unsaved = null;
  } catch {
    unsaved = on;
  }
  for (const listener of listeners) {
    listener();
  }
}

function subscribe(listener: () => void): () => void {
  const onStorage = (event: StorageEvent) => {
    if (event.key === KEY || event.key === null) {
      unsaved = null;
      listener();
    }
  };
  listeners.add(listener);
  window.addEventListener("storage", onStorage);
  return () => {
    listeners.delete(listener);
    window.removeEventListener("storage", onStorage);
  };
}

export function useAdminMode(): boolean {
  return useSyncExternalStore(subscribe, read, () => true);
}
