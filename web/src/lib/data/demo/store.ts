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

/** Uploads up to this size keep their bytes across a reload; larger ones fall back to a placeholder. */
export const KEPT_UPLOAD_MAX_BYTES = 1_500_000;
/** All kept uploads together, in characters of data URL: sessionStorage holds about 5 million. */
export const KEPT_UPLOADS_MAX_CHARS = 3_000_000;

function blobOf(dataUrl: string): Blob | null {
  const match = /^data:([^;,]*);base64,(.*)$/.exec(dataUrl);
  if (!match) return null;
  try {
    return new Blob([Uint8Array.from(atob(match[2]), (ch) => ch.charCodeAt(0))], { type: match[1] || "application/octet-stream" });
  } catch {
    return null;
  }
}

/**
 * Object URLs die with the page. After a reload every upload gets a new one made from its kept
 * bytes (`uploadData`); an upload that was too large to keep shows a placeholder instead.
 */
export function reviveUploads(db: DemoDb): void {
  const fresh = new Map<string, string>();
  const urlOf = (id: unknown): string => {
    if (typeof id !== "string") return UPLOAD_PLACEHOLDER;
    let url = fresh.get(id);
    if (!url) {
      const blob = db.uploadData[id] && typeof URL.createObjectURL === "function" ? blobOf(db.uploadData[id]) : null;
      url = blob ? URL.createObjectURL(blob) : UPLOAD_PLACEHOLDER;
      fresh.set(id, url);
    }
    return url;
  };
  const visit = (value: unknown): void => {
    if (!value || typeof value !== "object") return;
    const ref = value as { id?: unknown; url?: unknown };
    if (typeof ref.url === "string" && ref.url.startsWith("blob:")) ref.url = urlOf(ref.id);
    for (const child of Object.values(value)) visit(child);
  };
  const { uploadData, ...rows } = db;
  void uploadData;
  visit(rows);
}

function load(): DemoDb {
  const saved = storage()?.getItem(STORAGE_KEY);
  if (saved) {
    try {
      const db = JSON.parse(saved) as DemoDb;
      if (db.schema === DEMO_SCHEMA) {
        reviveUploads(db);
        return db;
      }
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
        // Storage full: give up the kept upload bytes (those files show a placeholder after a
        // reload) rather than lose every change made since the last save.
        try {
          store.db.uploadData = {};
          storage()?.setItem(STORAGE_KEY, JSON.stringify(store.db));
        } catch {
          // Storage blocked: the demo still works until the next reload.
        }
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
