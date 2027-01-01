import { useLocation } from "react-router-dom";

const KEY = "townpet:next";
const KEPT_FOR = 24 * 60 * 60 * 1000;
const ACCOUNT_PAGES = ["/login", "/signup", "/verify-email", "/password/reset"];

/** Only an address on this site: the value comes from the address bar. */
export function internalPath(candidate: string | null) {
  return candidate && /^\/(?![/\\])/.test(candidate) ? candidate : null;
}

/** The query that brings a visitor back to this page. The account pages pass on the one they were given. */
export function useNextQuery() {
  const { pathname, search, hash } = useLocation();
  const next = ACCOUNT_PAGES.includes(pathname)
    ? internalPath(new URLSearchParams(search).get("next"))
    : pathname + search + hash;
  return next ? `?next=${encodeURIComponent(next)}` : "";
}

/** A link in our mail opens a new tab, so the page to return to waits in this browser. */
export function rememberNext(candidate: string | null) {
  const path = internalPath(candidate);
  try {
    if (path) localStorage.setItem(KEY, JSON.stringify({ path, savedAt: Date.now() }));
    else localStorage.removeItem(KEY);
  } catch { /* A browser may refuse storage; then the visitor lands on the profile. */ }
}

export function takeNext() {
  try {
    const stored = JSON.parse(localStorage.getItem(KEY) ?? "null") as { path: string; savedAt: number } | null;
    localStorage.removeItem(KEY);
    return stored && Date.now() - stored.savedAt < KEPT_FOR ? internalPath(stored.path) : null;
  } catch { return null; }
}
