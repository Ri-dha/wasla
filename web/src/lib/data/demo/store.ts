import { DEMO_SCHEMA, type DemoDb } from "./db";
import { buildSeed } from "./seed";
import { UPLOAD_PLACEHOLDER } from "./seed/files";

const STORAGE_KEY = "wasla-demo";

export interface DemoStore {
  /** The live rows. The demo source reads and changes these in place, then calls `save`. */
  db: DemoDb;
  /** Writes the rows to sessionStorage so a reload keeps the demo where it was. */
  save(): void;
  /** Back to the seed; forgets the session and everything changed in this tab. */
  reset(): void;
}

function storage(): Storage | null {
  try {
    return typeof window !== "undefined" ? window.sessionStorage : null;
  } catch {
    return null;
  }
}

function freshDb(): DemoDb {
  return structuredClone(buildSeed());
}

/** Object URLs die with the page, so files uploaded before a reload fall back to a placeholder. */
function dropDeadObjectUrls(text: string): string {
  return text.replace(/"url":"blob:[^"]*"/g, `"url":"${UPLOAD_PLACEHOLDER}"`);
}

function load(): DemoDb {
  const saved = storage()?.getItem(STORAGE_KEY);
  if (saved) {
    try {
      const db = JSON.parse(dropDeadObjectUrls(saved)) as DemoDb;
      if (db.schema === DEMO_SCHEMA) return db;
    } catch {
      // A broken copy is as good as none.
    }
  }
  return freshDb();
}

/** `persist: false` keeps everything in memory only (tests, server rendering). */
export function createDemoStore(options: { persist?: boolean } = {}): DemoStore {
  const persist = options.persist ?? true;
  const store: DemoStore = {
    db: persist ? load() : freshDb(),
    save() {
      if (!persist) return;
      try {
        storage()?.setItem(STORAGE_KEY, JSON.stringify(store.db));
      } catch {
        // Storage full or blocked: the demo still works until the next reload.
      }
    },
    reset() {
      store.db = freshDb();
      if (persist) storage()?.removeItem(STORAGE_KEY);
    },
  };
  return store;
}

let shared: DemoStore | null = null;

/** The one store the app uses. */
export function getDemoStore(): DemoStore {
  if (!shared) shared = createDemoStore();
  return shared;
}

/** Puts the demo back to its starting state and signs out. */
export function resetDemo(): void {
  getDemoStore().reset();
}
