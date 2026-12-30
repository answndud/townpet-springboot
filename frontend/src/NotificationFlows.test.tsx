import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import App from "./App";

function response(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

let unread: Set<string>;
let requests: string[];

beforeEach(() => {
  unread = new Set(["one", "two"]);
  requests = [];
  const item = (id: string, targetPath: string | null) => ({ id, type: "GATHERING", title: `알림 ${id}`, body: "본문", targetPath, readAt: unread.has(id) ? null : "2026-12-30T09:00:00Z", createdAt: "2026-12-30T08:00:00Z" });
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
    const path = String(input);
    requests.push(`${init?.method ?? "GET"} ${path}`);
    if (path.endsWith("/members/me")) return Promise.resolve(response({ id: "member-1", nickname: "회원", role: "MEMBER" }));
    if (path.endsWith("/auth/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
    if (path.endsWith("/notifications/unread-count")) return Promise.resolve(response({ count: unread.size }));
    if (path.endsWith("/notifications/one/read")) { unread.delete("one"); return Promise.resolve(response(item("one", "/gatherings"))); }
    if (path.endsWith("/notifications/read-all")) { unread.clear(); return Promise.resolve(response({ count: 2 })); }
    if (path.endsWith("/api/v1/notifications")) return Promise.resolve(response([item("one", "/gatherings"), item("two", "//example.com")]));
    return Promise.resolve(response([]));
  }));
  document.cookie = "XSRF-TOKEN=csrf-token; path=/";
  render(<MemoryRouter initialEntries={["/notifications"]}><App /></MemoryRouter>);
});

afterEach(() => {
  document.cookie = "XSRF-TOKEN=; Max-Age=0; path=/";
  vi.unstubAllGlobals();
});

describe("Notification journeys", () => {
  it("marks a notification as read and opens its page", async () => {
    expect(await screen.findByRole("button", { name: "내 계정 읽지 않은 알림 2" })).toBeInTheDocument();

    fireEvent.click(await screen.findByRole("button", { name: /알림 one/ }));

    expect(await screen.findByRole("heading", { level: 1, name: "동네 모임" })).toBeInTheDocument();
    expect(requests.some((request) => request.startsWith("PATCH") && request.endsWith("/one/read"))).toBe(true);
    expect(await screen.findByRole("button", { name: "내 계정 읽지 않은 알림 1" })).toBeInTheDocument();
  });

  it("marks every notification as read at once", async () => {
    fireEvent.click(await screen.findByRole("button", { name: "모두 읽음" }));

    await waitFor(() => expect(screen.queryByText("안 읽음")).not.toBeInTheDocument());
    expect(await screen.findByRole("button", { name: "내 계정" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "모두 읽음" })).not.toBeInTheDocument();
  });
});
