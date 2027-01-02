import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { Link, MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import { writeBody } from "./testing";

const PUBLICATION_ID = "0198f342-13d7-7000-8000-000000000001";

// Posts and comments can be edited for seven days.
const RECENT = new Date(Date.now() - 60 * 60 * 1000).toISOString();

function response(body: unknown, status = 200) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: body === undefined ? undefined : { "content-type": "application/json" },
  });
}

function publication() {
  return {
    id: PUBLICATION_ID,
    type: "FREE_BOARD",
    title: "저녁 산책 정보를 나눠요",
    body: "공원 입구가 한산해요.",
    authorId: "00000000-0000-4000-8000-000000000201",
    lifecycle: "ACTIVE",
    createdAt: RECENT,
    updatedAt: RECENT,
    version: 0,
  };
}

afterEach(() => {
  document.cookie = "XSRF-TOKEN=; Max-Age=0; path=/";
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("Publication journeys", () => {
  it("creates a member free-board publication and opens its direct detail route", async () => {
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) {
        return Promise.resolve(
          response({
            id: "00000000-0000-4000-8000-000000000201",
            nickname: "demo-member-1",
            role: "MEMBER",
            bio: null,
            neighborhoodId: "00000000-0000-4000-8000-000000000101",
            pets: [],
            showPublicPosts: true,
            showPublicComments: true,
            showPublicPets: true,
            showPublicReactions: true,
          }),
        );
      }
      if (path.endsWith("/api/v1/auth/csrf")) {
        return Promise.resolve(response({ token: "csrf-token" }));
      }
      if (path.endsWith("/api/v1/publications") && init?.method === "POST") {
        return Promise.resolve(response(publication(), 201));
      }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`)) {
        return Promise.resolve(response(publication()));
      }
      return Promise.reject(new Error(`Unexpected request: ${path}`));
    });
    vi.stubGlobal("fetch", fetchMock);
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";

    render(
      <MemoryRouter initialEntries={["/posts/new"]}>
        <App />
      </MemoryRouter>,
    );

    expect(await screen.findByRole("heading", { name: "글쓰기" })).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("제목"), {
      target: { value: "저녁 산책 정보를 나눠요" },
    });
    writeBody("공원 입구가 한산해요.");
    fireEvent.click(screen.getByRole("button", { name: "등록" }));

    expect(
      await screen.findByRole("heading", { name: "저녁 산책 정보를 나눠요" }),
    ).toBeInTheDocument();
    expect(screen.getByText("공원 입구가 한산해요.")).toBeInTheDocument();
    await waitFor(() => {
      const createCall = fetchMock.mock.calls.find(
        ([input, init]) =>
          String(input).endsWith("/api/v1/publications") && init?.method === "POST",
      );
      expect(createCall?.[1]?.body).toBe(
        JSON.stringify({
          title: "저녁 산책 정보를 나눠요",
          body: "공원 입구가 한산해요.",
        }),
      );
    });
  });

  it("lets the author edit and delete with the loaded publication version", async () => {
    let currentPublication = {
      ...publication(),
      animalInterestCode: "DOG",
      animalCommunityCodes: ["DOG", "CAT"],
    };
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) {
        return Promise.resolve(
          response({
            id: currentPublication.authorId,
            nickname: "demo-member-1",
            role: "MEMBER",
            bio: null,
            neighborhoodId: "00000000-0000-4000-8000-000000000101",
            pets: [],
            showPublicPosts: true,
            showPublicComments: true,
            showPublicPets: true,
            showPublicReactions: true,
          }),
        );
      }
      if (path.endsWith("/api/v1/auth/csrf")) {
        return Promise.resolve(response({ token: "csrf-token" }));
      }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`) && init?.method === "PUT") {
        currentPublication = {
          ...currentPublication,
          title: "수정한 산책 정보",
          body: "수정한 공원 정보입니다.",
          version: 1,
        };
        return Promise.resolve(response(currentPublication));
      }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`) && init?.method === "DELETE") {
        return Promise.resolve(response(undefined, 204));
      }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`)) {
        return Promise.resolve(response(currentPublication));
      }
      if (path.endsWith("/api/v1/members/me/posts")) {
        return Promise.resolve(response([]));
      }
      if (path.includes("/api/v1/discovery?")) {
        return Promise.resolve(response({ items: [], page: { nextCursor: null, hasNext: false } }));
      }
      return Promise.reject(new Error(`Unexpected request: ${path}`));
    });
    vi.stubGlobal("fetch", fetchMock);
    vi.spyOn(window, "confirm").mockReturnValue(true);
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";

    render(
      <MemoryRouter initialEntries={[`/posts/${PUBLICATION_ID}/edit`]}>
        <App />
      </MemoryRouter>,
    );

    expect(await screen.findByRole("heading", { name: "글 수정" })).toBeInTheDocument();
    expect(screen.getByRole("checkbox", { name: "강아지" })).toBeChecked();
    expect(screen.getByRole("checkbox", { name: "고양이" })).toBeChecked();
    fireEvent.change(screen.getByLabelText("제목"), { target: { value: "수정한 산책 정보" } });
    writeBody("수정한 공원 정보입니다.");
    fireEvent.click(screen.getByRole("button", { name: "수정 저장" }));

    expect(await screen.findByRole("heading", { name: "수정한 산책 정보" })).toBeInTheDocument();
    const editCall = fetchMock.mock.calls.find(([, init]) => init?.method === "PUT");
    expect(editCall?.[1]?.body).toBe(
      JSON.stringify({
        title: "수정한 산책 정보",
        body: "수정한 공원 정보입니다.",
        bodyStyles: [],
        type: "FREE_BOARD",
        version: 0,
        animalInterestCode: "DOG",
        animalCommunityCodes: ["DOG", "CAT"],
      }),
    );

    fireEvent.click(await screen.findByRole("button", { name: "삭제" }));
    expect(await screen.findByRole("heading", { name: "내가 쓴 글" })).toBeInTheDocument();
    const deleteCall = fetchMock.mock.calls.find(([, init]) => init?.method === "DELETE");
    expect(deleteCall?.[1]?.body).toBe(JSON.stringify({ version: 1 }));
  });

  it("lets the author of an old post only take its photos off", async () => {
    const removed: string[] = [];
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ id: publication().authorId, nickname: "나", role: "MEMBER", pets: [] }));
      if (init?.method === "DELETE") { removed.push(path); return Promise.resolve(response(undefined, 204)); }
      if (path.includes("attachments")) return Promise.resolve(response([{ id: "photo-1", contentType: "image/jpeg", byteSize: 2048, url: "https://media.test/a" }]));
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`)) return Promise.resolve(response({ ...publication(), createdAt: "2026-08-10T09:00:00Z" }));
      return Promise.resolve(response({}, 404));
    }));
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";
    render(<MemoryRouter initialEntries={[`/posts/${PUBLICATION_ID}`]}><App /></MemoryRouter>);

    fireEvent.click(await screen.findByRole("link", { name: "사진 빼기" }));
    fireEvent.click(await screen.findByRole("button", { name: "올린 사진 1 빼기" }));
    expect(screen.queryByLabelText("제목")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "저장" }));

    expect(await screen.findByRole("heading", { name: publication().title })).toBeInTheDocument();
    expect(removed).toEqual([expect.stringMatching(/photo-1$/)]);
  });

  it("lets a non-member comment on a public post and labels the author clearly", async () => {
    let guestComment: {
      id: string;
      publicationId: string;
      authorId: null;
      authorType: "GUEST";
      parentCommentId: null;
      body: string;
      lifecycle: "ACTIVE";
      createdAt: string;
      updatedAt: string;
      version: number;
    } | null = {
      id: "guest-comment",
      publicationId: PUBLICATION_ID,
      authorId: null,
      authorType: "GUEST",
      parentCommentId: null,
      body: "산책 정보 감사합니다.",
      lifecycle: "ACTIVE",
      createdAt: RECENT,
      updatedAt: RECENT,
      version: 0,
    };
    let hasGuestComment = false;
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response(undefined, 401));
      if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}/comments`)) {
        return Promise.resolve(response({ items: hasGuestComment && guestComment ? [guestComment] : [] }));
      }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`)) {
        return Promise.resolve(response(publication()));
      }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}/reaction`)) {
        return Promise.resolve(response({ active: false, count: 0 }));
      }
      if (path.endsWith(`/api/guest/posts/${PUBLICATION_ID}/comments`) && init?.method === "POST") {
        hasGuestComment = true;
        return Promise.resolve(response(guestComment, 201));
      }
      if (path.endsWith(`/api/guest/posts/${PUBLICATION_ID}/comments/guest-comment`) && init?.method === "PATCH") {
        guestComment = { ...guestComment!, body: "수정한 산책 정보", version: 1 };
        return Promise.resolve(response(guestComment));
      }
      if (path.endsWith(`/api/guest/posts/${PUBLICATION_ID}/comments/guest-comment`) && init?.method === "DELETE") {
        guestComment = null;
        hasGuestComment = false;
        return Promise.resolve(response(undefined, 204));
      }
      return Promise.reject(new Error(`Unexpected request: ${path}`));
    });
    vi.stubGlobal("fetch", fetchMock);
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";

    render(
      <MemoryRouter initialEntries={[`/posts/${PUBLICATION_ID}`]}>
        <App />
      </MemoryRouter>,
    );

    fireEvent.change(await screen.findByLabelText("댓글 관리 비밀번호"), {
      target: { value: "guest-password" },
    });
    fireEvent.change(screen.getByLabelText("댓글"), {
      target: { value: "산책 정보 감사합니다." },
    });
    fireEvent.click(screen.getByRole("button", { name: "댓글 등록" }));

    expect(await screen.findByText("비회원")).toBeInTheDocument();
    const submitCall = fetchMock.mock.calls.find(([input, init]) =>
      String(input).endsWith(`/api/guest/posts/${PUBLICATION_ID}/comments`) && init?.method === "POST",
    );
    expect(submitCall?.[1]?.body).toBe(JSON.stringify({ password: "guest-password", body: "산책 정보 감사합니다." }));
    expect(fetchMock.mock.calls.some(([input]) => String(input).endsWith("/api/guest/authors"))).toBe(false);

    fireEvent.click(screen.getByRole("button", { name: "수정" }));
    fireEvent.change(screen.getByLabelText("댓글 비밀번호"), { target: { value: "guest-password" } });
    fireEvent.change(screen.getByLabelText("댓글 내용"), { target: { value: "수정한 산책 정보" } });
    fireEvent.click(screen.getByRole("button", { name: "수정 저장" }));
    await waitFor(() => expect(fetchMock.mock.calls.some(([, init]) => init?.method === "PATCH")).toBe(true));
    expect(await screen.findByText("수정한 산책 정보")).toBeInTheDocument();
    const editCall = fetchMock.mock.calls.find(([, init]) => init?.method === "PATCH");
    expect(editCall?.[1]?.body).toBe(JSON.stringify({ password: "guest-password", version: 0, body: "수정한 산책 정보" }));

    fireEvent.click(screen.getByRole("button", { name: "삭제" }));
    fireEvent.change(screen.getByLabelText("댓글 비밀번호"), { target: { value: "guest-password" } });
    fireEvent.click(screen.getByRole("button", { name: "댓글 삭제" }));
    await waitFor(() => expect(fetchMock.mock.calls.some(([, init]) => init?.method === "DELETE")).toBe(true));
  });

  it("lets a member manage a comment written before signing in, with its password", async () => {
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";
    const written = { id: "guest-comment", publicationId: PUBLICATION_ID, authorId: null, authorType: "GUEST", parentCommentId: null, body: "로그인 전에 쓴 댓글", createdAt: new Date().toISOString(), updatedAt: new Date().toISOString(), version: 0 };
    let password = "";
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ id: "00000000-0000-4000-8000-000000000202", nickname: "viewer", role: "MEMBER", pets: [] }));
      if (init?.method === "DELETE" && path.endsWith(`/api/guest/posts/${PUBLICATION_ID}/comments/guest-comment`)) {
        password = (JSON.parse(String(init.body)) as { password: string }).password;
        return Promise.resolve(response(undefined, password === "guest-password" ? 204 : 401));
      }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}/comments`)) return Promise.resolve(response({ items: [written] }));
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`)) return Promise.resolve(response(publication()));
      return Promise.resolve(response({}, 404));
    }));
    render(<MemoryRouter initialEntries={[`/posts/${PUBLICATION_ID}`]}><App /></MemoryRouter>);

    const comment = (await screen.findByText("로그인 전에 쓴 댓글")).closest("article")!;
    fireEvent.click(await within(comment).findByRole("button", { name: "삭제" }));
    fireEvent.change(within(comment).getByLabelText("댓글 비밀번호"), { target: { value: "wrong-password" } });
    fireEvent.click(within(comment).getByRole("button", { name: "댓글 삭제" }));
    expect(await screen.findByText("댓글 비밀번호가 일치하지 않습니다.")).toBeInTheDocument();
    fireEvent.change(within(comment).getByLabelText("댓글 비밀번호"), { target: { value: "guest-password" } });
    fireEvent.click(within(comment).getByRole("button", { name: "댓글 삭제" }));
    await waitFor(() => expect(screen.queryByText("로그인 전에 쓴 댓글")).not.toBeInTheDocument());
  });

  it("shows a guest post author without member links or relationship actions", async () => {
    const fetchMock = vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) {
        return Promise.resolve(response({ id: "00000000-0000-4000-8000-000000000202", nickname: "viewer", role: "MEMBER", pets: [] }));
      }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}/comments`)) return Promise.resolve(response({ items: [] }));
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`)) {
        return Promise.resolve(response({ ...publication(), authorId: null }));
      }
      return Promise.reject(new Error(`Unexpected request: ${path}`));
    });
    vi.stubGlobal("fetch", fetchMock);

    render(
      <MemoryRouter initialEntries={[`/posts/${PUBLICATION_ID}`]}>
        <App />
      </MemoryRouter>,
    );

    expect(await screen.findByRole("button", { name: "신고" })).toBeInTheDocument();
    expect(screen.getByText("비회원")).toBeInTheDocument();
    expect(document.querySelector('a[href^="/members/"]')).toBeNull();
    expect(screen.queryByRole("button", { name: "팔로우" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "차단" })).not.toBeInTheDocument();
    expect(fetchMock.mock.calls.some(([input]) => String(input).endsWith("/relationship"))).toBe(false);
  });

  it("lets a guest delete their post from its own page and says when the password is missing", async () => {
    vi.spyOn(window, "confirm").mockReturnValue(true);
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";
    const sent: unknown[] = [];
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
      if (init?.method === "DELETE") { sent.push([path, JSON.parse(String(init.body))]); return Promise.resolve(response(undefined)); }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}/comments`)) return Promise.resolve(response({ items: [] }));
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`)) return Promise.resolve(response({ ...publication(), authorId: null }));
      return Promise.resolve(response({}, 401));
    }));
    render(<MemoryRouter initialEntries={[`/posts/${PUBLICATION_ID}`]}><App /></MemoryRouter>);

    fireEvent.click(await screen.findByRole("button", { name: "비회원 삭제" }));
    fireEvent.click(screen.getByRole("button", { name: "삭제" }));
    expect(await screen.findByText(/관리 비밀번호를 8자 이상/)).toBeInTheDocument();
    expect(sent).toEqual([]);
    fireEvent.change(screen.getByLabelText("관리 비밀번호"), { target: { value: "guest-password" } });
    fireEvent.click(screen.getByRole("button", { name: "삭제" }));
    await waitFor(() => expect(sent).toEqual([[`/api/guest/posts/${PUBLICATION_ID}`, { password: "guest-password", version: 0 }]]));
  });

  it("names the first missing field of a guest post instead of sending it", async () => {
    const send = vi.fn((_input: RequestInfo | URL, _init?: RequestInit) => Promise.resolve(response({ token: "csrf", items: [] })));
    vi.stubGlobal("fetch", send);
    render(<MemoryRouter initialEntries={["/guest/posts/new"]}><App /></MemoryRouter>);
    const submit = await screen.findByRole("button", { name: "비회원으로 등록" });
    fireEvent.click(submit);
    expect(await screen.findByText("제목을 입력해 주세요.")).toBeInTheDocument();
    expect(screen.getByLabelText("제목")).toHaveFocus();

    fireEvent.change(screen.getByLabelText("제목"), { target: { value: "산책 이야기" } });
    writeBody("오늘 다녀왔어요");
    fireEvent.change(screen.getByLabelText("글 관리 비밀번호"), { target: { value: "short" } });
    fireEvent.click(submit);
    expect(await screen.findByText("글 관리 비밀번호를 8자 이상 입력해 주세요.")).toBeInTheDocument();
    expect(send.mock.calls.filter(([, init]) => init?.method === "POST")).toEqual([]);
  });

  it("publishes a guest post with only its own password", async () => {
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";
    const sent: unknown[] = [];
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
      if (path.endsWith("/api/v1/posting-rules")) return Promise.resolve(response({ posts: true, comments: true }));
      if (init?.method === "POST" && path.includes("/api/guest/")) { sent.push([path, JSON.parse(String(init.body))]); return Promise.resolve(response({ id: PUBLICATION_ID }, 201)); }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}/comments`)) return Promise.resolve(response({ items: [] }));
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`)) return Promise.resolve(response({ ...publication(), authorId: null }));
      return Promise.resolve(response({}, 401));
    }));
    render(<MemoryRouter initialEntries={["/guest/posts/new"]}><App /></MemoryRouter>);

    fireEvent.change(await screen.findByLabelText("제목"), { target: { value: "산책 친구" } });
    writeBody("같이 걸어요");
    fireEvent.change(screen.getByLabelText("글 관리 비밀번호"), { target: { value: "guest-password" } });
    fireEvent.click(screen.getByRole("button", { name: "비회원으로 등록" }));
    expect(await screen.findByRole("button", { name: "비회원 삭제" })).toBeInTheDocument();
    expect(sent).toEqual([["/api/guest/posts", { password: "guest-password", title: "산책 친구", body: "같이 걸어요" }]]);
  });

  describe("comments of a signed-in member", () => {
    const ME = "00000000-0000-4000-8000-000000000202";
    const comment = (id: string, body: string, more: object = {}) => ({ id, publicationId: PUBLICATION_ID, authorId: ME, authorNickname: "나", authorType: "MEMBER", parentCommentId: null, body, lifecycle: "ACTIVE", createdAt: RECENT, updatedAt: RECENT, version: 0, ...more });

    function open(items: unknown[]) {
      const sent: unknown[] = [];
      vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
        const path = String(input);
        if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ id: ME, nickname: "나", role: "MEMBER", pets: [] }));
        if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
        if (init?.method === "PUT") {
          sent.push([path, JSON.parse(String(init.body))]);
          return Promise.resolve(response({ active: true, count: 3 }));
        }
        if (init?.method === "PATCH") {
          sent.push([path, JSON.parse(String(init.body))]);
          return Promise.resolve(response(comment("c1", "고친 댓글", { updatedAt: "2026-08-10T10:00:00Z", version: 1 })));
        }
        if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}/comments`)) return Promise.resolve(response({ items, nextCursor: null }));
        if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`)) return Promise.resolve(response(publication()));
        return Promise.resolve(response({}, 404));
      }));
      document.cookie = "XSRF-TOKEN=csrf-token; path=/";
      render(<MemoryRouter initialEntries={[`/posts/${PUBLICATION_ID}`]}><App /></MemoryRouter>);
      return sent;
    }

    it("marks the writer of the post and counts a like", async () => {
      const sent = open([comment("c1", "글쓴이 댓글", { authorId: publication().authorId, authorNickname: "두부네", likeCount: 2, liked: false }), comment("c2", "남의 댓글", { authorId: "someone", authorNickname: "보리네" })]);
      const first = (await screen.findByText("글쓴이 댓글")).closest("article")!;
      const second = screen.getByText("남의 댓글").closest("article")!;
      expect(within(first).getByText("글쓴이")).toBeInTheDocument();
      expect(within(second).queryByText("글쓴이")).not.toBeInTheDocument();

      fireEvent.click(await within(first).findByRole("button", { name: "추천 2", pressed: false }));
      expect(await within(first).findByRole("button", { name: "추천 3", pressed: true })).toBeInTheDocument();
      expect(sent).toEqual([[expect.stringMatching(/\/comments\/c1\/like$/), { active: true }]]);
    });

    it("saves an edit without a password and marks the comment", async () => {
      const sent = open([comment("c1", "처음 댓글"), comment("c2", "남의 댓글", { authorId: "someone" })]);

      const mine = (await screen.findByText("처음 댓글")).closest("article")!;
      expect(within(screen.getByText("남의 댓글").closest("article")!).queryByRole("button", { name: "수정" })).not.toBeInTheDocument();
      expect(mine).not.toHaveTextContent("수정됨");
      fireEvent.click(within(mine).getByRole("button", { name: "수정" }));
      expect(screen.queryByLabelText("댓글 비밀번호")).not.toBeInTheDocument();
      fireEvent.change(screen.getByLabelText("댓글 내용"), { target: { value: " 고친 댓글 " } });
      fireEvent.click(screen.getByRole("button", { name: "수정 저장" }));

      // The text box holds the same words until the edit is saved.
      await waitFor(() => expect(screen.queryByLabelText("댓글 내용")).not.toBeInTheDocument());
      expect(screen.getByText("고친 댓글").closest("article")).toHaveTextContent("수정됨");
      expect(sent).toEqual([[expect.stringMatching(/\/comments\/c1$/), { version: 0, body: "고친 댓글" }]]);
    });

    it("answers a report and a failed delete under the comment it is about", async () => {
      open([comment("c1", "내 댓글"), comment("c2", "광고 댓글", { authorId: "someone" })]);
      vi.stubGlobal("confirm", () => true);

      const mine = (await screen.findByText("내 댓글")).closest("article")!;
      fireEvent.click(within(mine).getByRole("button", { name: "삭제" }));
      expect(await within(mine).findByRole("alert")).toHaveTextContent("댓글을 삭제하지 못했습니다.");

      const other = screen.getByText("광고 댓글").closest("article")!;
      fireEvent.click(within(other).getByRole("button", { name: "신고" }));
      fireEvent.click(within(other).getByLabelText("스팸·홍보"));
      fireEvent.click(within(other).getByRole("button", { name: "신고 접수" }));
      expect(await within(other).findByRole("alert")).toHaveTextContent("댓글 신고를 접수하지 못했습니다.");
    });

    it("offers no edit but still a delete once a comment is seven days old", async () => {
      open([comment("c1", "오래된 댓글", { createdAt: "2026-08-10T09:00:00Z" })]);

      const old = (await screen.findByText("오래된 댓글")).closest("article")!;
      expect(within(old).queryByRole("button", { name: "수정" })).not.toBeInTheDocument();
      expect(within(old).getByRole("button", { name: "삭제" })).toBeInTheDocument();
    });

    it("does not say that writing is stopped while a reply is open", async () => {
      open([comment("c1", "내 댓글")]);

      fireEvent.click(await screen.findByRole("button", { name: "답글" }));
      expect(screen.getByPlaceholderText("답글을 입력하세요")).toBeInTheDocument();
      expect(screen.queryByText(/글쓰기를 잠시 멈췄습니다/)).not.toBeInTheDocument();
    });

    it("keeps the replies of a removed comment", async () => {
      open([comment("r1", "첫 답글", { parentCommentId: "gone" }), comment("c2", "다른 댓글"), comment("r2", "둘째 답글", { parentCommentId: "gone" })]);

      const placeholder = (await screen.findByText("볼 수 없는 댓글입니다")).closest("article")!;
      expect(within(placeholder).getByText("첫 답글")).toBeInTheDocument();
      expect(within(placeholder).getByText("둘째 답글")).toBeInTheDocument();
      expect(within(placeholder).queryByText("다른 댓글")).not.toBeInTheDocument();
    });
  });

  it("loads further comment pages with the cursor and does not repeat comments", async () => {
    const comment = (id: string, text: string) => ({
      id,
      publicationId: PUBLICATION_ID,
      authorId: null,
      authorType: "GUEST",
      parentCommentId: null,
      body: text,
      lifecycle: "ACTIVE",
      createdAt: RECENT,
      updatedAt: RECENT,
      version: 0,
    });
    const fetchMock = vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response(undefined, 401));
      if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}/comments?cursor=page-two`)) {
        // The server repeats the last comment of page one; the screen must show it once.
        return Promise.resolve(response({ items: [comment("c2", "두 번째 댓글"), comment("c3", "세 번째 댓글")], nextCursor: null }));
      }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}/comments`)) {
        return Promise.resolve(response({ items: [comment("c1", "첫 번째 댓글"), comment("c2", "두 번째 댓글")], nextCursor: "page-two" }));
      }
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}`)) return Promise.resolve(response(publication()));
      if (path.endsWith(`/api/v1/publications/${PUBLICATION_ID}/reaction`)) return Promise.resolve(response({ active: false, count: 0 }));
      return Promise.reject(new Error(`Unexpected request: ${path}`));
    });
    vi.stubGlobal("fetch", fetchMock);
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";

    render(
      <MemoryRouter initialEntries={[`/posts/${PUBLICATION_ID}`]}>
        <App />
      </MemoryRouter>,
    );

    expect(await screen.findByText("첫 번째 댓글")).toBeInTheDocument();
    expect(screen.queryByText("세 번째 댓글")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "댓글 더 보기" }));

    expect(await screen.findByText("세 번째 댓글")).toBeInTheDocument();
    expect(screen.getAllByText("두 번째 댓글")).toHaveLength(1);
    expect(screen.queryByRole("button", { name: "댓글 더 보기" })).not.toBeInTheDocument();
  });

  describe("detail page requests", () => {
    const OTHER_ID = "0198f342-13d7-7000-8000-000000000002";
    const base = `/api/v1/publications/${PUBLICATION_ID}`;
    const viewer = (role: string) => ({ id: "00000000-0000-4000-8000-000000000202", nickname: "viewer", role, pets: [] });

    // Every request stays pending until the test answers it, and rejects when its signal is aborted.
    function heldFetch() {
      const calls: string[] = [];
      const pending = new Map<string, (result: Response) => void>();
      vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
        const path = String(input);
        calls.push(path);
        return new Promise((resolve, reject) => {
          pending.set(path, resolve);
          init?.signal?.addEventListener("abort", () => reject(new DOMException("aborted", "AbortError")));
        });
      }));
      const count = (path: string) => calls.filter((call) => call === path).length;
      const answer = async (path: string, body: unknown, status = 200) => {
        await waitFor(() => expect(pending.has(path)).toBe(true));
        await act(async () => pending.get(path)!(response(body, status)));
      };
      return { calls, count, answer };
    }

    function renderDetail() {
      render(
        <MemoryRouter initialEntries={[`/posts/${PUBLICATION_ID}`]}>
          <Link to={`/posts/${OTHER_ID}`}>다른 글</Link>
          <App />
        </MemoryRouter>,
      );
    }

    it("asks for the reaction with the post and the bookmark once the member is known, each only once", async () => {
      const { calls, count, answer } = heldFetch();
      renderDetail();

      await waitFor(() => expect(calls).toContain(`${base}/reaction`));
      expect(calls).toContain(base);
      expect(calls).not.toContain(`${base}/bookmark`);

      await answer("/api/v1/members/me", viewer("MEMBER"));
      await waitFor(() => expect(calls).toContain(`${base}/bookmark`));

      await answer(base, publication());
      expect(await screen.findByRole("button", { name: "추천" })).toBeDisabled();
      expect(screen.getByRole("button", { name: "저장" })).toBeDisabled();

      await answer(`${base}/reaction`, { active: true, count: 3 });
      await answer(`${base}/bookmark`, { active: true });
      expect(screen.getByRole("button", { name: "추천 취소" })).toBeEnabled();
      expect(screen.getByRole("button", { name: "저장 취소" })).toBeEnabled();

      await waitFor(() => expect(calls.some((call) => call.endsWith("/relationship"))).toBe(true));
      await new Promise((resolve) => setTimeout(resolve, 20));
      expect(count(`${base}/reaction`)).toBe(1);
      expect(count(`${base}/bookmark`)).toBe(1);
    });

    it("does not ask for the member-only bookmark and relationship as a moderator", async () => {
      const { calls, count, answer } = heldFetch();
      renderDetail();
      await answer("/api/v1/members/me", viewer("MODERATOR"));
      await answer(base, publication());
      await answer(`${base}/reaction`, { active: false, count: 3 });

      expect(await screen.findByLabelText("추천 수")).toHaveTextContent("추천 3");
      await new Promise((resolve) => setTimeout(resolve, 20));
      expect(count(`${base}/reaction`)).toBe(1);
      expect(calls.filter((call) => /\/(bookmark|relationship)$/.test(call))).toEqual([]);
    });

    it("lets a moderator remove a guest's post and leaves the page", async () => {
      const { calls, answer } = heldFetch();
      vi.spyOn(window, "prompt").mockReturnValue("광고 글입니다");
      document.cookie = "XSRF-TOKEN=csrf-token; path=/";
      renderDetail();
      await answer("/api/v1/members/me", viewer("MODERATOR"));
      await answer(base, { ...publication(), authorId: null });

      fireEvent.click(await screen.findByRole("button", { name: "숨기기" }));
      const visibility = `/api/admin/moderation/posts/${PUBLICATION_ID}/visibility`;
      await waitFor(() => expect(calls.some((call) => call === visibility || call.endsWith("/auth/csrf"))).toBe(true));
      if (!calls.includes(visibility)) await answer("/api/v1/auth/csrf", { token: "csrf-token" });
      await answer(visibility, { id: PUBLICATION_ID, lifecycle: "HIDDEN" });

      const request = vi.mocked(fetch).mock.calls.find(([input]) => String(input) === visibility)?.[1];
      expect(JSON.parse(String(request?.body))).toEqual({ visible: false, reason: "광고 글입니다" });
      await waitFor(() => expect(screen.queryByRole("heading", { name: publication().title })).not.toBeInTheDocument());
    });

    it("keeps the like and bookmark buttons disabled when the previous post's requests are aborted", async () => {
      const { answer } = heldFetch();
      const other = `/api/v1/publications/${OTHER_ID}`;
      renderDetail();
      await answer("/api/v1/members/me", viewer("MEMBER"));
      await answer(base, publication());
      expect(await screen.findByRole("button", { name: "추천" })).toBeDisabled();

      fireEvent.click(screen.getByRole("link", { name: "다른 글" }));
      await answer(other, { ...publication(), id: OTHER_ID, title: "다른 글 제목" });
      expect(await screen.findByRole("heading", { name: "다른 글 제목" })).toBeInTheDocument();
      expect(screen.getByRole("button", { name: "추천" })).toBeDisabled();
      expect(screen.getByRole("button", { name: "저장" })).toBeDisabled();

      await answer(`${other}/reaction`, { active: true, count: 1 });
      await answer(`${other}/bookmark`, { active: true });
      expect(screen.getByRole("button", { name: "추천 취소" })).toBeEnabled();
      expect(screen.getByRole("button", { name: "저장 취소" })).toBeEnabled();
    });

    it("shows the not-found state for a missing post even though its reaction also fails", async () => {
      const { calls, answer } = heldFetch();
      renderDetail();
      await answer(`${base}/reaction`, { status: 404 }, 404);
      await answer("/api/v1/members/me", undefined, 401);
      await answer(base, { status: 404 }, 404);

      expect(await screen.findByRole("heading", { name: "글을 열 수 없습니다" })).toBeInTheDocument();
      expect(screen.getByRole("alert")).toHaveTextContent("존재하지 않거나 삭제된 게시글입니다.");
      await new Promise((resolve) => setTimeout(resolve, 20));
      expect(calls).not.toContain(`${base}/bookmark`);
    });
  });

  it("loads the saved posts one page at a time and searches all of them", async () => {
    const saved = Array.from({ length: 5 }, (_, index) => ({
      ...publication(),
      id: `0198f342-13d7-7000-8000-00000000010${index}`,
      title: `저장한 산책 글 ${index}`,
      body: index === 3 ? "본문에만 있는 단어" : "본문",
    }));
    const fetchMock = vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) {
        return Promise.resolve(
          response({
            id: "00000000-0000-4000-8000-000000000201",
            nickname: "demo-member-1",
            role: "MEMBER",
            bio: null,
            neighborhoodId: "00000000-0000-4000-8000-000000000101",
            pets: [],
            showPublicPosts: true,
            showPublicComments: true,
            showPublicPets: true,
            showPublicReactions: true,
          }),
        );
      }
      if (path.includes("/bookmarks/publications?query=")) return Promise.resolve(response({ items: saved.slice(3, 4), nextCursor: null }));
      if (path.includes("/bookmarks/publications?cursor=second")) return Promise.resolve(response({ items: saved.slice(3), nextCursor: null }));
      if (path.includes("/api/v1/members/me/bookmarks/publications")) {
        return Promise.resolve(response({ items: saved.slice(0, 3), nextCursor: "second" }));
      }
      return Promise.resolve(response({ detail: "not found" }, 404));
    });
    vi.stubGlobal("fetch", fetchMock);

    render(
      <MemoryRouter initialEntries={["/saved"]}>
        <App />
      </MemoryRouter>,
    );

    const list = await screen.findByRole("region", { name: "저장한 게시글 목록" });
    fireEvent.click(await screen.findByRole("button", { name: "더 보기" }));
    await screen.findByRole("link", { name: "저장한 산책 글 4" });
    expect((await within(list).findAllByRole("link", { name: /^저장한 산책 글/ })).map((link) => link.textContent)).toEqual(
      saved.map((item) => item.title),
    );
    const postRequests = fetchMock.mock.calls
      .map(([input]) => String(input))
      .filter((path) => path.includes("/bookmarks") || path.includes("/api/v1/publications"));
    expect(postRequests).toEqual(["/api/v1/members/me/bookmarks/publications?", "/api/v1/members/me/bookmarks/publications?cursor=second"]);

    fireEvent.change(screen.getByLabelText("검색어"), { target: { value: "본문에만" } });
    fireEvent.submit(screen.getByRole("form", { name: "게시글 검색" }));
    await waitFor(() => expect(within(list).getAllByRole("link", { name: /^저장한 산책 글/ })).toHaveLength(1));
    expect(screen.getByRole("link", { name: "저장한 산책 글 3" })).toBeInTheDocument();
  });

  it("brings back a post its author deleted", async () => {
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ id: publication().authorId, nickname: "demo-member-1", role: "MEMBER", pets: [] }));
      if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
      if (path.endsWith("/restore") && init?.method === "POST") return Promise.resolve(response(publication()));
      if (path.includes("/publications/mine?deleted=true")) return Promise.resolve(response({ items: [{ ...publication(), lifecycle: "DELETED", version: 2 }], nextCursor: null }));
      return Promise.resolve(response([]));
    });
    vi.stubGlobal("fetch", fetchMock);
    render(<MemoryRouter initialEntries={["/my-posts?deleted=true"]}><App /></MemoryRouter>);

    fireEvent.click(await screen.findByRole("button", { name: "저녁 산책 정보를 나눠요 되돌리기" }));

    expect(await screen.findByRole("link", { name: "저녁 산책 정보를 나눠요" })).toBeInTheDocument();
    const call = fetchMock.mock.calls.find(([input]) => String(input).endsWith("/restore"));
    expect(JSON.parse(String(call?.[1]?.body))).toEqual({ version: 2 });
  });
});
