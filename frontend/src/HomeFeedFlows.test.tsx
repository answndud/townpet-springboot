import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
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
  const latestPost = {
    id: "0198f342-13d7-7000-8000-000000000006",
    kind: "PUBLICATION",
    type: "FREE_BOARD",
    title: "최신 전체글",
    body: "최신 전체글 본문입니다.",
    authorId: "00000000-0000-4000-8000-000000000201",
    authorNickname: "두부네",
    neighborhoodId: null,
    status: "ACTIVE",
    lifecycle: "ACTIVE",
    createdAt: "2026-08-12T08:00:00Z",
    updatedAt: "2026-08-12T08:00:00Z",
    version: 0,
    href: "/posts/0198f342-13d7-7000-8000-000000000006",
    recommendationCount: 3,
    commentCount: 7,
    viewCount: 1204,
  };
  const popularItem = { id: "0198f342-13d7-7000-8000-000000000005", type: "FREE_BOARD", animalInterestCode: "DOG", title: "추천받은 산책 이야기", body: "본문", createdAt: "2026-08-12T08:00:00Z", recommendationCount: 20, commentCount: 2, rank: 1 };
  const feedPage = (items: unknown[]) => response({ items, page: { nextCursor: null, hasNext: false } });

  function stubHome(popular: () => Response = () => feedPage([popularItem])) {
    const fetchMock = vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ title: "Unauthorized" }, 401));
      if (path.includes("/api/v1/discovery/popular")) return Promise.resolve(popular());
      if (path.includes("/api/v1/discovery")) return Promise.resolve(feedPage([latestPost]));
      return Promise.resolve(response([]));
    });
    vi.stubGlobal("fetch", fetchMock);
    render(<MemoryRouter initialEntries={["/"]}><App /></MemoryRouter>);
    return fetchMock;
  }

  it("shows popular and newest posts together, with who wrote each one and how it was received", async () => {
    stubHome();

    expect(await screen.findByRole("link", { name: "추천받은 산책 이야기" })).toHaveAttribute("href", `/posts/${popularItem.id}`);
    const row = within(await screen.findByRole("list", { name: "최신글 목록" })).getByRole("listitem");
    expect(within(row).getByRole("link", { name: "최신 전체글" })).toHaveAttribute("href", latestPost.href);
    expect(row).toHaveTextContent("두부네");
    expect(row).toHaveTextContent("조회 1,204");
    expect(row).toHaveTextContent("추천 3");
    expect(within(row).getByLabelText("댓글 7개")).toBeInTheDocument();
  });

  it("filters the newest posts by kind and searches from the header", async () => {
    const fetchMock = stubHome();
    fireEvent.click(await screen.findByRole("button", { name: "질문" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith("/api/v1/discovery?limit=20&type=QA_QUESTION", expect.anything()));

    fireEvent.change(screen.getByRole("searchbox", { name: "글 검색" }), { target: { value: "산책" } });
    fireEvent.click(screen.getByRole("button", { name: "검색" }));
    expect(await screen.findByRole("heading", { name: "‘산책’ 검색 결과" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "인기글" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "제목" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith("/api/v1/discovery?limit=20&query=%EC%82%B0%EC%B1%85&searchField=TITLE", expect.anything()));
  });

  it("keeps the newest posts readable when popular posts cannot be loaded", async () => {
    stubHome(() => response({ title: "Unavailable" }, 503));

    expect(await screen.findByRole("alert")).toHaveTextContent("인기글을 불러오지 못했습니다.");
    expect(await screen.findByRole("link", { name: "최신 전체글" })).toBeInTheDocument();
  });

  // Holds the session response so the assertions run while the role is still unknown.
  function renderWithPendingSession(url: string, items: unknown[]) {
    let resolveSession: (value: Response) => void = () => {};
    const session = new Promise<Response>((resolve) => { resolveSession = resolve; });
    const fetchMock = vi.fn<typeof fetch>((input) => String(input).endsWith("/api/v1/members/me")
      ? session
      : Promise.resolve(feedPage(/\/(gatherings|listings|alerts)\?/.test(String(input)) ? [] : items)));
    vi.stubGlobal("fetch", fetchMock);
    render(<MemoryRouter initialEntries={[url]}><App /></MemoryRouter>);
    return {
      feedRequests: () => fetchMock.mock.calls.filter(([input]) => String(input).includes("/api/v1/discovery")),
      resolveSession: (body: unknown, status = 200) => act(async () => { resolveSession(response(body, status)); await session; }),
    };
  }

  const member = (role: string) => ({ id: "00000000-0000-4000-8000-000000000201", nickname: "demo", role, pets: [] });

  it("shows the feed before the session resolves and does not request it again afterwards", async () => {
    const { feedRequests, resolveSession } = renderWithPendingSession("/?view=popular", [popularItem]);

    expect(await screen.findByRole("link", { name: "추천받은 산책 이야기" })).toBeInTheDocument();
    expect(feedRequests()).toHaveLength(1);

    await resolveSession(member("MEMBER"));

    expect(await screen.findByRole("link", { name: "글쓰기" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "추천받은 산책 이야기" })).toBeInTheDocument();
    expect(feedRequests()).toHaveLength(1);
  });

  it.each([
    ["member", member("MEMBER"), 200, "/posts/new"],
    ["guest", {}, 401, "/guest/posts/new"],
    ["moderator", member("MODERATOR"), 200, null],
  ])("holds the write button's space until the role is known for a %s", async (_name, body, status, href) => {
    const { feedRequests, resolveSession } = renderWithPendingSession("/?q=없는글", []);

    expect(await screen.findByText(/검색 결과가 없습니다/)).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "글쓰기" })).not.toBeInTheDocument();
    expect(screen.getByText("글쓰기")).not.toBeVisible();

    await resolveSession(body, status);

    if (href) {
      expect(await screen.findByRole("link", { name: "글쓰기" })).toHaveAttribute("href", href);
    } else {
      await waitFor(() => expect(screen.queryByText("글쓰기")).not.toBeInTheDocument());
    }
    expect(feedRequests()).toHaveLength(1);
  });
});
