import { afterEach, beforeEach, expect, it, vi } from "vitest";

const page = { items: [], page: { nextCursor: null, hasNext: false } };
let calls: string[];

beforeEach(() => {
  // The cache is off in test mode so that other tests see every request.
  vi.stubEnv("MODE", "production");
  document.cookie = "XSRF-TOKEN=x; path=/";
  calls = [];
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
    calls.push(`${init?.method ?? "GET"} ${String(input)}`);
    return Promise.resolve(new Response(JSON.stringify(page)));
  }));
});
afterEach(() => { vi.unstubAllEnvs(); vi.unstubAllGlobals(); vi.useRealTimers(); });

it("keeps a feed page for going back, until a write could have changed it", async () => {
  const { publicationApi } = await import("./api/client");
  const reads = () => calls.filter((call) => call.startsWith("GET")).length;
  await publicationApi.feed({});
  await publicationApi.view("post");
  await publicationApi.feed({});
  expect(reads()).toBe(1);

  await publicationApi.delete("post", 0);
  await publicationApi.feed({});
  expect(reads()).toBe(2);
});

it("ends a stalled read with an error", async () => {
  vi.useFakeTimers();
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((_input, init) => new Promise((_resolve, reject) => {
    init?.signal?.addEventListener("abort", () => reject(init.signal?.reason));
  })));
  const { apiFetch } = await import("./api/client");
  const failure = expect(apiFetch("/api/v1/slow")).rejects.toMatchObject({ name: "TimeoutError" });
  await vi.advanceTimersByTimeAsync(15_000);
  await failure;
});
