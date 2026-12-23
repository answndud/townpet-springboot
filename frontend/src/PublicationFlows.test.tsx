import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";

const PUBLICATION_ID = "0198f342-13d7-7000-8000-000000000001";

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
    createdAt: "2026-08-10T09:00:00Z",
    updatedAt: "2026-08-10T09:00:00Z",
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

    expect(await screen.findByRole("heading", { name: "새 글 작성" })).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("제목"), {
      target: { value: "저녁 산책 정보를 나눠요" },
    });
    fireEvent.change(screen.getByLabelText("본문"), {
      target: { value: "공원 입구가 한산해요." },
    });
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

    expect(await screen.findByRole("heading", { name: "게시글 수정" })).toBeInTheDocument();
    fireEvent.click(screen.getByText("동물 게시판 선택"));
    expect(screen.getByRole("checkbox", { name: "강아지" })).toBeChecked();
    expect(screen.getByRole("checkbox", { name: "고양이" })).toBeChecked();
    fireEvent.change(screen.getByLabelText("제목"), { target: { value: "수정한 산책 정보" } });
    fireEvent.change(screen.getByLabelText("본문"), { target: { value: "수정한 공원 정보입니다." } });
    fireEvent.click(screen.getByRole("button", { name: "변경 사항 저장" }));

    expect(await screen.findByRole("heading", { name: "수정한 산책 정보" })).toBeInTheDocument();
    const editCall = fetchMock.mock.calls.find(([, init]) => init?.method === "PUT");
    expect(editCall?.[1]?.body).toBe(
      JSON.stringify({
        title: "수정한 산책 정보",
        body: "수정한 공원 정보입니다.",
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
      createdAt: "2026-08-10T09:00:00Z",
      updatedAt: "2026-08-10T09:00:00Z",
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

    fireEvent.change(await screen.findByLabelText("댓글 관리 비밀번호 입력"), {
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

  it("loads further comment pages with the cursor and does not repeat comments", async () => {
    const comment = (id: string, text: string) => ({
      id,
      publicationId: PUBLICATION_ID,
      authorId: null,
      authorType: "GUEST",
      parentCommentId: null,
      body: text,
      lifecycle: "ACTIVE",
      createdAt: "2026-08-10T09:00:00Z",
      updatedAt: "2026-08-10T09:00:00Z",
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
});
