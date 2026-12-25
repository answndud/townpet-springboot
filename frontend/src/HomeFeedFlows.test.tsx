import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";

function response(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json" },
  });
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("Home feed journeys", () => {
  it("opens on HOT and switches to the existing all-posts view", async () => {
    const fetchMock = vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ title: "Unauthorized" }, 401));
      if (path.includes("/api/v1/discovery/popular")) {
        return Promise.resolve(response({
          items: [{ id: "0198f342-13d7-7000-8000-000000000005", title: "추천받은 산책 이야기", body: "인기글 본문입니다.", createdAt: "2026-08-12T08:00:00Z", recommendationCount: 20, rank: 1 }],
        }));
      }
      return Promise.resolve(response({
        items: [{
          id: "0198f342-13d7-7000-8000-000000000006",
          kind: "PUBLICATION",
          type: "FREE_BOARD",
          title: "최신 전체글",
          body: "최신 전체글 본문입니다.",
          authorId: "00000000-0000-4000-8000-000000000201",
          neighborhoodId: null,
          status: "ACTIVE",
          lifecycle: "ACTIVE",
          createdAt: "2026-08-12T08:00:00Z",
          updatedAt: "2026-08-12T08:00:00Z",
          version: 0,
          href: "/posts/0198f342-13d7-7000-8000-000000000006",
        }],
        page: { nextCursor: null, hasNext: false },
      }));
    });
    vi.stubGlobal("fetch", fetchMock);

    render(<MemoryRouter initialEntries={["/"]}><App /></MemoryRouter>);

    expect(await screen.findByRole("heading", { name: "HOT 글" })).toBeInTheDocument();
    expect(await screen.findByRole("heading", { name: "추천받은 산책 이야기" })).toBeInTheDocument();
    expect(await screen.findByText("추천 20")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /^전체$/ }));
    expect(await screen.findByRole("heading", { name: "최신 전체글" })).toBeInTheDocument();
    fireEvent.change(screen.getByRole("combobox", { name: "검색 위치" }), { target: { value: "TITLE" } });
    fireEvent.change(screen.getByRole("textbox", { name: "검색어" }), { target: { value: "산책" } });
    fireEvent.click(screen.getByRole("button", { name: "검색" }));
    expect(fetchMock).toHaveBeenLastCalledWith(
      "/api/v1/discovery?limit=20&query=%EC%82%B0%EC%B1%85&searchField=TITLE",
      expect.objectContaining({ credentials: "include" }),
    );
    expect(await screen.findByRole("heading", { name: "최신 전체글" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "HOT" }));
    expect(await screen.findByRole("heading", { name: "HOT 글" })).toBeInTheDocument();
  });

  // Holds the session response so the assertions run while the role is still unknown.
  function renderWithPendingSession(url: string, items: unknown[]) {
    let resolveSession: (value: Response) => void = () => {};
    const session = new Promise<Response>((resolve) => { resolveSession = resolve; });
    const fetchMock = vi.fn<typeof fetch>((input) => String(input).endsWith("/api/v1/members/me")
      ? session
      : Promise.resolve(response({ items, page: { nextCursor: null, hasNext: false } })));
    vi.stubGlobal("fetch", fetchMock);
    render(<MemoryRouter initialEntries={[url]}><App /></MemoryRouter>);
    return {
      feedRequests: () => fetchMock.mock.calls.filter(([input]) => String(input).includes("/api/v1/discovery")),
      resolveSession: (body: unknown, status = 200) => act(async () => { resolveSession(response(body, status)); await session; }),
    };
  }

  const member = (role: string) => ({ id: "00000000-0000-4000-8000-000000000201", nickname: "demo", role, pets: [] });
  const popularItem = { id: "0198f342-13d7-7000-8000-000000000005", title: "추천받은 산책 이야기", body: "본문", createdAt: "2026-08-12T08:00:00Z" };

  it("shows the feed before the session resolves and does not request it again afterwards", async () => {
    const { feedRequests, resolveSession } = renderWithPendingSession("/", [popularItem]);

    expect(await screen.findByRole("heading", { name: "추천받은 산책 이야기" })).toBeInTheDocument();
    expect(feedRequests()).toHaveLength(1);

    await resolveSession(member("MEMBER"));

    expect(await screen.findByRole("link", { name: "글쓰기" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "추천받은 산책 이야기" })).toBeInTheDocument();
    expect(feedRequests()).toHaveLength(1);
  });

  it.each([
    ["member", member("MEMBER"), 200, "/posts/new"],
    ["guest", {}, 401, "/guest/posts/new"],
    ["moderator", member("MODERATOR"), 200, null],
  ])("holds the write buttons' space until the role is known for a %s", async (_name, body, status, href) => {
    const { feedRequests, resolveSession } = renderWithPendingSession("/?view=all", []);

    expect(await screen.findByRole("heading", { name: "게시글 없음" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "글쓰기" })).not.toBeInTheDocument();
    const placeholders = screen.getAllByText("글쓰기");
    expect(placeholders).toHaveLength(2);
    placeholders.forEach((label) => expect(label).not.toBeVisible());

    await resolveSession(body, status);

    if (href) {
      await waitFor(() => expect(screen.getAllByRole("link", { name: "글쓰기" })).toHaveLength(2));
      screen.getAllByRole("link", { name: "글쓰기" }).forEach((link) => expect(link).toHaveAttribute("href", href));
    } else {
      await waitFor(() => expect(screen.queryByText("글쓰기")).not.toBeInTheDocument());
    }
    expect(feedRequests()).toHaveLength(1);
  });
});
