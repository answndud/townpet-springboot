import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

type Client = typeof import("./client");
type Pending = { path: string; resolve: (body: unknown) => void };

const POST = "post-1";
const OTHER_POST = "post-2";
const DETAIL = `/api/v1/publications/${POST}`;
const BOOKMARKS = "/api/v1/members/me/bookmarks";

let client: Client;
let viewer: string;
let held: Pending[];
let holdGets: boolean;
let gets: string[];

function response(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

beforeEach(async () => {
  // cachedGet is bypassed in test mode; run these against the production path.
  vi.stubEnv("MODE", "production");
  vi.resetModules();
  document.cookie = "XSRF-TOKEN=test-token; path=/";
  viewer = "A";
  held = [];
  holdGets = false;
  gets = [];
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
    const path = String(input);
    if (init?.method && init.method !== "GET") return Promise.resolve(response({}));
    gets.push(path);
    if (holdGets) return new Promise((resolve) => held.push({ path, resolve: (body) => resolve(response(body)) }));
    return Promise.resolve(response(path === BOOKMARKS ? [`saved-by-${viewer}`] : { title: `seen-by-${viewer}` }));
  }));
  client = await import("./client");
});

afterEach(() => {
  document.cookie = "XSRF-TOKEN=; Max-Age=0; path=/";
  vi.useRealTimers();
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
});

const count = (path: string) => gets.filter((item) => item === path).length;

describe("cached GET responses", () => {
  it("reuses fresh responses and shares concurrent requests", async () => {
    vi.useFakeTimers({ toFake: ["Date"] });
    await Promise.all([client.publicationApi.detail(POST), client.publicationApi.detail(POST)]);
    await client.publicationApi.detail(POST);
    await client.memberApi.bookmarks();
    await client.memberApi.bookmarks();
    expect(count(DETAIL)).toBe(1);
    expect(count(BOOKMARKS)).toBe(1);

    vi.advanceTimersByTime(30_000);
    await client.publicationApi.detail(POST);
    expect(count(DETAIL)).toBe(2);
  });

  it.each([
    ["logout", () => client.authApi.logout()],
    ["login", () => client.authApi.login("b@example.com", "password")],
  ])("does not show the previous viewer's data after %s", async (_name, changeAccount) => {
    await client.memberApi.bookmarks();
    await client.publicationApi.detail(POST);
    await client.catalogApi.neighborhoods();

    viewer = "B";
    // Listeners reload synchronously, so the cache has to be empty before the event.
    let bookmarksAtEvent: Promise<string[]> | undefined;
    const listener = () => { bookmarksAtEvent = client.memberApi.bookmarks(); };
    window.addEventListener("townpet:auth-change", listener);
    await changeAccount();
    window.removeEventListener("townpet:auth-change", listener);

    expect(await bookmarksAtEvent).toEqual(["saved-by-B"]);
    expect(await client.publicationApi.detail(POST)).toEqual({ title: "seen-by-B" });
    await client.catalogApi.neighborhoods();
    expect(count("/api/v1/catalog/neighborhoods")).toBe(1);
  });

  it("does not let a request from before the account change write its response back", async () => {
    holdGets = true;
    const requestOfA = client.memberApi.bookmarks();
    await client.authApi.logout();
    const requestOfB = client.memberApi.bookmarks();
    expect(count(BOOKMARKS)).toBe(2);

    held[1].resolve(["saved-by-B"]);
    expect(await requestOfB).toEqual(["saved-by-B"]);
    held[0].resolve(["saved-by-A"]);
    expect(await requestOfA).toEqual(["saved-by-A"]);

    expect(await client.memberApi.bookmarks()).toEqual(["saved-by-B"]);
    expect(count(BOOKMARKS)).toBe(2);
  });

  it("keeps sharing the replacement request when the dropped one settles first", async () => {
    holdGets = true;
    const dropped = client.publicationApi.detail(POST);
    await client.publicationApi.delete(POST, 1);
    const replacement = client.publicationApi.detail(POST);
    held[0].resolve({ title: "old" });
    await dropped;

    const shared = client.publicationApi.detail(POST);
    expect(count(DETAIL)).toBe(2);
    held[1].resolve({ title: "new" });
    expect(await replacement).toEqual({ title: "new" });
    expect(await shared).toEqual({ title: "new" });
  });

  it.each<[string, () => Promise<unknown>, number]>([
    ["guest edit", () => client.guestApi.updatePublication(POST, { password: "p", title: "t", body: "b", bodyStyles: [], version: 1 }), 1],
    ["guest delete", () => client.guestApi.deletePublication(POST, { password: "p", version: 1 }), 1],
    ["moderator visibility change", async () => (await import("./admin")).adminModerationApi.setPublicationVisibility(POST, false, "r"), 1],
    ["relationship change", () => client.publicationApi.setRelationship("author", false, true), 2],
    ["moderator member action", async () => (await import("./admin")).adminModerationApi.memberAction("hide-content", "author", "r"), 2],
  ])("refetches a publication after a %s", async (_name, mutate, otherPostRequests) => {
    await client.publicationApi.detail(POST);
    await client.publicationApi.detail(OTHER_POST);
    await mutate();
    await client.publicationApi.detail(POST);
    await client.publicationApi.detail(OTHER_POST);
    expect(count(DETAIL)).toBe(2);
    expect(count(`/api/v1/publications/${OTHER_POST}`)).toBe(otherPostRequests);
  });
});
