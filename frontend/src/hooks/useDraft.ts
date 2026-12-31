import { useState } from "react";
import { useAuth } from "../auth/AuthContext";
import { type DraftFields, type DraftKey, readDraft, writeDraft } from "../utils/draft";

const same = (a: DraftFields, b: DraftFields) => Object.keys(a).every((name) => a[name] === b[name]);

/**
 * Form text that survives a reload, an ended session and leaving the page. Without a form name it is plain state, as
 * for the edit of a saved post. Call clear once the text is saved. Never put a password or an exact place in it.
 */
export function useDraft<T extends DraftFields>(form: string | null, initialValues: T) {
  const { status, member } = useAuth();
  const [initial] = useState(initialValues);
  const known = form && (status === "authenticated" || status === "anonymous");
  const key: DraftKey | null = known ? { owner: member?.id ?? null, form } : null;
  const name = key ? `${key.owner}:${key.form}` : null;
  const [state, setState] = useState(() => ({ name, values: (key && readDraft(key, initial)) ?? initial }));
  if (state.name !== name) {
    // Text typed before the member was known is kept; another member's text is not.
    const typed = state.name === null && !same(state.values, initial);
    setState({ name, values: typed ? state.values : (key && readDraft(key, initial)) ?? initial });
  }
  function set(values: T) {
    setState({ name, values });
    if (key) writeDraft(key, same(values, initial) ? null : values);
  }
  return [state.values, set, () => { if (key) writeDraft(key, null); }] as const;
}
