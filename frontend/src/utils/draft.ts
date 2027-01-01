const PREFIX = "townpet:draft:";
const KEPT_FOR = 7 * 24 * 60 * 60 * 1000;

export type DraftFields = Record<string, string>;
/** A guest may sit at a shared computer, so a guest's draft ends with the browser tab. */
export type DraftKey = { owner: string | null; form: string };

const storageOf = ({ owner }: DraftKey) => owner ? localStorage : sessionStorage;
const nameOf = ({ owner, form }: DraftKey) => `${PREFIX}${owner ?? "guest"}:${form}`;

// A browser may refuse storage. Writing a post must work without it.
function quietly<T>(work: () => T, otherwise: T): T {
  try { return work(); } catch { return otherwise; }
}

type Stored = { savedAt: number; values: DraftFields } | null;
const load = (key: DraftKey) => JSON.parse(storageOf(key).getItem(nameOf(key)) ?? "null") as Stored;

/** Someone who signs in goes on with what they wrote as a guest in this tab, if it is the newer text. */
export function readDraft<T extends DraftFields>(key: DraftKey, initial: T): T | null {
  return quietly(() => {
    let stored = load(key);
    const guestKey = { owner: null, form: key.form };
    const guest = key.owner ? load(guestKey) : null;
    if (guest && guest.savedAt > (stored?.savedAt ?? 0)) {
      stored = guest;
      localStorage.setItem(nameOf(key), JSON.stringify(guest));
      sessionStorage.removeItem(nameOf(guestKey));
    }
    if (!stored || Date.now() - stored.savedAt > KEPT_FOR) return null;
    const known = Object.entries(stored.values).filter(([name, value]) => name in initial && typeof value === "string");
    return { ...initial, ...Object.fromEntries(known) } as T;
  }, null);
}

export function writeDraft(key: DraftKey, values: DraftFields | null) {
  quietly(() => values
    ? storageOf(key).setItem(nameOf(key), JSON.stringify({ savedAt: Date.now(), values }))
    : storageOf(key).removeItem(nameOf(key)), undefined);
}

/** On logout, so that the next person at this browser cannot read them. */
export function clearDrafts() {
  for (const storage of quietly(() => [localStorage, sessionStorage], [])) {
    quietly(() => Object.keys(storage).filter((name) => name.startsWith(PREFIX)).forEach((name) => storage.removeItem(name)), undefined);
  }
}
