import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { Link, MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import { AuthProvider, useAuth } from "./auth/AuthContext";
import PublicMemberProfilePage from "./PublicMemberProfilePage";

const VIEWER_ID = "00000000-0000-4000-8000-000000000201";
const MEMBER_A = "00000000-0000-4000-8000-0000000000aa";
const MEMBER_B = "00000000-0000-4000-8000-0000000000bb";

type Flags = { showPublicPosts: boolean; showPublicComments: boolean; showPublicReactions: boolean };
type Reply = { body?: unknown; status?: number };
const VISIBLE: Flags = { showPublicPosts: true, showPublicComments: true, showPublicReactions: true };
const HIDDEN: Flags = { showPublicPosts: false, showPublicComments: false, showPublicReactions: false };

function profile(id: string, flags: Flags) {
  return { id, nickname: `member-${id.slice(-2)}`, bio: null, neighborhoodId: null, showPublicPets: false, pets: [], ...flags };
}

/** Replies by path relative to /api/v1/members; a promise keeps the request pending until it resolves. */
function mockApi(viewer: "MEMBER" | "MODERATOR" | "guest", replies: Record<string, Reply | Promise<Reply>>) {
  const requests: string[] = [];
  const signals: Record<string, AbortSignal | null | undefined> = {};
  vi.stubGlobal("fetch", vi.fn<typeof fetch>(async (input, init) => {
    const path = String(input).replace("/api/v1/members/", "");
    const method = init?.method ?? "GET";
    // The sidebar's own lists are not what these tests count.
    if (!String(input).startsWith("/api/v1/members/")) return new Response("[]", { status: 200, headers: { "content-type": "application/json" } });
    let reply: Reply | Promise<Reply>;
    if (path === "me") {
      reply = viewer === "guest" ? { status: 401 } : { body: { ...profile(VIEWER_ID, VISIBLE), role: viewer } };
    } else {
      requests.push(method === "GET" ? path : `${method} ${path}`);
      signals[path] = init?.signal;
      reply = replies[path] ?? (viewer === "guest" ? { status: 401 }
        : path.endsWith("/relationship") ? viewer === "MODERATOR" ? { status: 403 } : { body: { following: false, blocking: false } }
          : { body: [] });
    }
    const { body = {}, status = 200 } = await reply;
    return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
  }));
  return { requests, signals };
}

function deferred() {
  let resolve!: (reply: Reply) => void;
  const promise = new Promise<Reply>((done) => { resolve = done; });
  return { promise, resolve };
}

function CurrentUrl() {
  const { pathname, search } = useLocation();
  return <output data-testid="url">{pathname + search}</output>;
}

function AuthStatus() {
  return <output data-testid="auth">{useAuth().status}</output>;
}

function renderPage(initialPath = `/members/${MEMBER_A}`) {
  render(
    <MemoryRouter initialEntries={[initialPath]}>
      <AuthProvider>
        <Link to={`/members/${MEMBER_B}`}>다음 회원</Link>
        <CurrentUrl />
        <AuthStatus />
        <Routes>
          <Route path="/members/:memberId" element={<PublicMemberProfilePage />} />
          <Route path="/login" element={<p>로그인 화면</p>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

const settle = () => act(() => new Promise((done) => setTimeout(done, 20)));
const post = (title: string) => ({ body: [{ id: title, title, body: "본문", createdAt: "2026-08-10T09:00:00Z", updatedAt: "2026-08-10T09:00:00Z" }] });
const comment = (body: string) => ({ body: [{ id: body, publicationId: "p", body, createdAt: "2026-08-10T09:00:00Z" }] });

afterEach(() => vi.unstubAllGlobals());

describe("Public member profile requests", () => {
  it("requests posts before the profile answers and only once", async () => {
    const pendingProfile = deferred();
    const { requests } = mockApi("MEMBER", { [MEMBER_A]: pendingProfile.promise, [`${MEMBER_A}/publications`]: post("산책 후기") });
    renderPage();

    await waitFor(() => expect(requests).toContain(`${MEMBER_A}/publications`));
    expect(screen.getByText("프로필을 불러오는 중...")).toBeInTheDocument();
    pendingProfile.resolve({ body: profile(MEMBER_A, VISIBLE) });

    expect(await screen.findByRole("link", { name: "산책 후기" })).toBeInTheDocument();
    await settle();
    expect([...requests].sort()).toEqual([MEMBER_A, `${MEMBER_A}/publications`, `${MEMBER_A}/relationship`]);
  });

  it("loads visible comments and reactions once when their tab opens", async () => {
    const { requests } = mockApi("MEMBER", {
      [MEMBER_A]: { body: profile(MEMBER_A, VISIBLE) },
      [`${MEMBER_A}/comments`]: comment("좋은 글이에요"),
      [`${MEMBER_A}/reactions`]: { body: [{ publicationId: "p", title: "좋았던 글", type: "LIKE", createdAt: "2026-08-10T09:00:00Z" }] },
    });
    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "댓글" }));
    expect(await screen.findByRole("link", { name: "좋은 글이에요" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "추천" }));
    expect(await screen.findByRole("link", { name: "좋았던 글" })).toBeInTheDocument();
    await settle();
    expect(requests.filter((path) => path.endsWith("/comments"))).toHaveLength(1);
    expect(requests.filter((path) => path.endsWith("/reactions"))).toHaveLength(1);
  });

  it("lets members delete their own comments even when others cannot see them", async () => {
    vi.stubGlobal("confirm", () => true);
    const replies: Record<string, Reply> = {
      [VIEWER_ID]: { body: profile(VIEWER_ID, HIDDEN) },
      [`${VIEWER_ID}/comments`]: { body: [{ id: "c1", path: "/posts/p", body: "내 댓글", createdAt: "2026-08-10T09:00:00Z", version: 3 }] },
    };
    mockApi("MEMBER", replies);
    renderPage(`/members/${VIEWER_ID}?tab=comments`);

    const remove = await screen.findByRole("button", { name: "댓글 삭제: 내 댓글" });
    replies[`${VIEWER_ID}/comments`] = { body: [] };
    fireEvent.click(remove);

    expect(await screen.findByText("아직 활동이 없습니다.")).toBeInTheDocument();
    const sent = vi.mocked(fetch).mock.calls.find(([path]) => path === "/api/comments/c1");
    expect(sent?.[1]).toMatchObject({ method: "DELETE", body: JSON.stringify({ version: 3 }) });
  });

  it("shows hidden sections as private without requesting comments or reactions", async () => {
    const { requests } = mockApi("MEMBER", { [MEMBER_A]: { body: profile(MEMBER_A, HIDDEN) } });
    renderPage();

    for (const name of ["쓴 글", "댓글", "추천", "쓴 글"]) {
      fireEvent.click(await screen.findByRole("button", { name }));
      await settle();
      expect(screen.getByText("공개하지 않았습니다.")).toBeInTheDocument();
      expect(screen.getByText("공개하지 않은 활동입니다.")).toBeInTheDocument();
      expect(screen.queryByText("아직 활동이 없습니다.")).not.toBeInTheDocument();
    }
    expect([...requests].sort()).toEqual([MEMBER_A, `${MEMBER_A}/publications`, `${MEMBER_A}/relationship`]);
  });

  it("does not request the relationship for a moderator", async () => {
    const { requests } = mockApi("MODERATOR", { [MEMBER_A]: { body: profile(MEMBER_A, VISIBLE) }, [`${MEMBER_A}/publications`]: post("산책 후기") });
    renderPage();

    expect(await screen.findByRole("link", { name: "산책 후기" })).toBeInTheDocument();
    await settle();
    expect([...requests].sort()).toEqual([MEMBER_A, `${MEMBER_A}/publications`]);
    expect(screen.queryByRole("button", { name: "팔로우" })).not.toBeInTheDocument();
  });

  it("requests posts once when the session resolves before the profile", async () => {
    const pendingProfile = deferred();
    const { requests } = mockApi("MEMBER", { [MEMBER_A]: pendingProfile.promise, [`${MEMBER_A}/publications`]: post("산책 후기") });
    renderPage();
    expect(screen.getByTestId("auth")).toHaveTextContent("loading");
    await waitFor(() => expect(screen.getByTestId("auth")).toHaveTextContent("authenticated"));
    await settle();
    pendingProfile.resolve({ body: profile(MEMBER_A, VISIBLE) });

    expect(await screen.findByRole("link", { name: "산책 후기" })).toBeInTheDocument();
    await settle();
    expect(requests.filter((path) => path.endsWith("/publications"))).toHaveLength(1);
  });

  it("requests only the profile for a known guest who opens it inside the app", async () => {
    const { requests } = mockApi("guest", {});
    renderPage("/");
    await waitFor(() => expect(screen.getByTestId("auth")).toHaveTextContent("anonymous"));

    fireEvent.click(screen.getByRole("link", { name: "다음 회원" }));
    expect(await screen.findByText("로그인 화면")).toBeInTheDocument();
    await settle();
    expect(requests).toEqual([MEMBER_B]);
  });

  it("sends a guest to login without requesting the relationship", async () => {
    const { requests } = mockApi("guest", {});
    renderPage();

    expect(await screen.findByText("로그인 화면")).toBeInTheDocument();
    expect(screen.getByTestId("url")).toHaveTextContent(`/login?next=/members/${MEMBER_A}`);
    expect([...requests].sort()).toEqual([MEMBER_A, `${MEMBER_A}/publications`]);
  });

  it("still follows a member and reloads the relationship", async () => {
    const { requests } = mockApi("MEMBER", { [MEMBER_A]: { body: profile(MEMBER_A, VISIBLE) } });
    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "팔로우" }));
    await waitFor(() => expect(requests.filter((path) => path === `${MEMBER_A}/relationship`)).toHaveLength(2));
    expect(requests).toContain(`PUT ${MEMBER_A}/relationship`);
  });

  it("aborts the previous member's posts when navigating to another member", async () => {
    const latePosts = deferred();
    const { signals } = mockApi("MEMBER", {
      [MEMBER_A]: { body: profile(MEMBER_A, VISIBLE) },
      [`${MEMBER_A}/publications`]: latePosts.promise,
      [MEMBER_B]: { body: profile(MEMBER_B, VISIBLE) },
      [`${MEMBER_B}/publications`]: post("B의 글"),
    });
    renderPage();
    await screen.findByRole("heading", { name: "member-aa님의 프로필" });

    fireEvent.click(screen.getByRole("link", { name: "다음 회원" }));
    expect(await screen.findByRole("link", { name: "B의 글" })).toBeInTheDocument();
    expect(signals[`${MEMBER_A}/publications`]?.aborted).toBe(true);
    latePosts.resolve(post("A의 글"));
    await settle();
    expect(screen.getByRole("link", { name: "B의 글" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "A의 글" })).not.toBeInTheDocument();
  });

  it("does not apply the previous member's visibility to the next member", async () => {
    const { requests } = mockApi("MEMBER", {
      [MEMBER_A]: { body: profile(MEMBER_A, VISIBLE) },
      [`${MEMBER_A}/comments`]: comment("A의 댓글"),
      [MEMBER_B]: { body: profile(MEMBER_B, HIDDEN) },
    });
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "댓글" }));
    await screen.findByRole("link", { name: "A의 댓글" });

    fireEvent.click(screen.getByRole("link", { name: "다음 회원" }));
    expect(await screen.findByRole("heading", { name: "member-bb님의 프로필" })).toBeInTheDocument();
    await settle();
    expect(screen.queryByRole("link", { name: "A의 댓글" })).not.toBeInTheDocument();
    expect(requests).not.toContain(`${MEMBER_B}/comments`);
  });
});
