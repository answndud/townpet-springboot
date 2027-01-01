import { useState } from "react";
import { useAuth } from "../auth/AuthContext";
import { type DraftFields, type DraftKey, readDraft, writeDraft } from "../utils/draft";

/** An edit has a draft of its own, which ends when the saved post changes. */
export const draftName = (form: string, item?: { id: string; version: number }) => item ? `${form}:${item.id}:${item.version}` : form;

const same = (a: DraftFields, b: DraftFields) => Object.keys(a).every((name) => a[name] === b[name]);

/**
 * Form text that survives a reload, an ended session and leaving the page. Without a form name it is plain state.
 * Call clear once the text is saved. Never put a password or an exact place in it. `choices` are fields such as a board
 * that are kept along with a text, but are not worth a draft by themselves.
 */
export function useDraft<T extends DraftFields>(form: string | null, initialValues: T, choices: ReadonlyArray<keyof T> = []) {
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
    if (key) writeDraft(key, Object.keys(initial).every((field) => choices.includes(field) || values[field] === initial[field]) ? null : values);
  }
  return [state.values, set, () => { if (key) writeDraft(key, null); }] as const;
}
