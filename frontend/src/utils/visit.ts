import { usageApi } from "../api/client";

const COUNTED = "townpet.visit";

/** Counts one visit per browser tab with the host name of the site it came from. */
export function countVisit() {
  try {
    if (sessionStorage.getItem(COUNTED)) return;
    sessionStorage.setItem(COUNTED, "1");
  } catch {
    return; // Without storage every page load would count.
  }
  let host: string | null = null;
  try { host = new URL(document.referrer).hostname || null; } catch { /* Opened directly. */ }
  usageApi.visit(host === window.location.hostname ? null : host);
}
