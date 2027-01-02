import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";

function response(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

/** Answers as a signed-in moderator; `api` handles the requests of the page itself. */
function open(path: string, api: (path: string, init?: RequestInit) => unknown) {
  const fetchMock = vi.fn<typeof fetch>((input, init) => {
    const url = String(input);
    if (url.endsWith("/api/v1/members/me")) return Promise.resolve(response({ id: "moderator-id", nickname: "운영자", role: "MODERATOR" }));
    if (url.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
    const body = api(url, init);
    return body === undefined ? Promise.reject(new Error(`Unexpected request: ${url}`)) : Promise.resolve(response(body));
  });
  vi.stubGlobal("fetch", fetchMock);
  document.cookie = "XSRF-TOKEN=csrf-token; path=/";
  render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>);
  return (suffix: string) => {
    const call = fetchMock.mock.calls.find(([input, init]) => String(input).endsWith(suffix) && init?.method === "PATCH");
    return call ? JSON.parse(String(call[1]?.body)) : null;
  };
}

afterEach(() => {
  document.cookie = "XSRF-TOKEN=; Max-Age=0; path=/";
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("Admin moderation", () => {
  it("makes a hidden post public again", async () => {
    let hidden = true;
    vi.spyOn(window, "confirm").mockReturnValue(true);
    const sent = open("/admin/hidden-posts", (path, init) => {
      if (path.endsWith("/api/admin/moderation/posts/post-1/visibility") && init?.method === "PATCH") {
        hidden = false;
        return { id: "post-1", lifecycle: "ACTIVE" };
      }
      if (path.endsWith("/api/admin/moderation/content")) return [];
      if (path.endsWith("/api/admin/moderation/posts")) return hidden ? [{ id: "post-1", title: "잘못 숨긴 글", excerpt: "본문", guest: true, reason: "운영자 판단", hiddenAt: "2026-12-30T09:00:00Z" }] : [];
    });

    fireEvent.click(await screen.findByRole("button", { name: "다시 공개" }));

    expect(await screen.findByText("숨긴 글 없음")).toBeInTheDocument();
    expect(sent("/visibility")).toEqual({ visible: true, reason: "운영자 판단" });
  });

  it("erases the chosen hidden posts and keeps the one that still has a report", async () => {
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(false);
    const erased: unknown[] = [];
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const url = String(input);
      if (url.endsWith("/members/me")) return Promise.resolve(response({ id: "moderator-id", nickname: "운영자", role: "MODERATOR" }));
      if (url.endsWith("/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
      if (url.endsWith("/moderation/removals")) {
        const body = JSON.parse(String(init?.body)); erased.push(body);
        return Promise.resolve(body.id === "reported" ? new Response(JSON.stringify({ code: "OPEN_REPORT" }), { status: 409, headers: { "content-type": "application/problem+json" } }) : new Response(null, { status: 204 }));
      }
      const row = (id: string) => ({ id, title: `글 ${id}`, excerpt: "본문", reason: "광고", hiddenAt: "2026-12-30T09:00:00Z" });
      if (url.endsWith("/moderation/posts")) return Promise.resolve(response([{ ...row("one"), guest: false }, { ...row("reported"), guest: false }, { ...row("kept"), guest: false }]));
      return Promise.resolve(response(url.endsWith("/moderation/content") ? [{ ...row("two"), kind: "GATHERING" }] : []));
    }));
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";
    render(<MemoryRouter initialEntries={["/admin/hidden-posts"]}><App /></MemoryRouter>);
    for (const id of ["one", "two", "reported"]) fireEvent.click(await screen.findByRole("checkbox", { name: `글 ${id} 선택` }));
    fireEvent.click(screen.getByRole("button", { name: "선택한 글 삭제" }));
    expect(confirm).toHaveBeenCalledWith(expect.stringContaining("되돌릴 수 없습니다"));
    expect(erased).toEqual([]);

    confirm.mockReturnValue(true);
    fireEvent.click(screen.getByRole("button", { name: "선택한 글 삭제" }));
    expect(await screen.findByText("글 2개를 영구 삭제했습니다.")).toBeInTheDocument();
    expect(screen.getByRole("alert")).toHaveTextContent("1개는 처리하지 않은 신고가 있어");
    expect(erased).toHaveLength(3);
    expect(erased).toContainEqual({ kind: "PUBLICATION", id: "one", reason: "광고" });
    expect(erased).toContainEqual({ kind: "GATHERING", id: "two", reason: "광고" });
    expect(screen.queryByText("글 one")).not.toBeInTheDocument();
    expect(screen.getByText("글 kept")).toBeInTheDocument();
    expect(screen.getByRole("checkbox", { name: "글 reported 선택" })).toBeChecked();
  });

  it("erases a listing from its own page after the operator gives a reason", async () => {
    const prompt = vi.spyOn(window, "prompt").mockReturnValue(null);
    const sent: unknown[] = [];
    open("/marketplace/listing-1", (path, init) => {
      if (path.endsWith("/moderation/removals")) { sent.push(JSON.parse(String(init?.body))); return {}; }
      if (path.endsWith("/listings/listing-1")) return { id: "listing-1", ownerMemberId: "member-1", kind: "SELL", status: "AVAILABLE", title: "광고 글", description: "본문", priceKrw: 1000, createdAt: "2026-12-30T09:00:00Z", updatedAt: "2026-12-30T09:00:00Z", version: 0 };
      return [];
    });
    fireEvent.click(await screen.findByRole("button", { name: "삭제" }));
    expect(sent).toEqual([]);
    prompt.mockReturnValue("광고");
    fireEvent.click(screen.getByRole("button", { name: "삭제" }));
    expect(await screen.findByRole("heading", { level: 1, name: /거래/ })).toBeInTheDocument();
    expect(sent).toEqual([{ kind: "MARKETPLACE", id: "listing-1", reason: "광고" }]);
  });

  it("removes a listing from its own page", async () => {
    vi.spyOn(window, "prompt").mockReturnValue("광고 글입니다");
    const sent = open("/marketplace/listing-1", (path, init) => {
      if (path.endsWith("/api/admin/moderation/content/MARKETPLACE/listing-1/visibility") && init?.method === "PATCH") return { kind: "MARKETPLACE", id: "listing-1", visible: false };
      if (path.endsWith("/listings/listing-1")) return { id: "listing-1", ownerMemberId: "member-1", kind: "SELL", status: "AVAILABLE", title: "광고 글", description: "본문", priceKrw: 1000, createdAt: "2026-12-30T09:00:00Z", updatedAt: "2026-12-30T09:00:00Z", version: 0 };
      return [];
    });

    fireEvent.click(await screen.findByRole("button", { name: "숨기기" }));

    expect(await screen.findByRole("heading", { level: 1, name: /거래/ })).toBeInTheDocument();
    expect(sent("/visibility")).toEqual({ visible: false, reason: "광고 글입니다" });
  });

  it("hides a reported listing from the report", async () => {
    const report = { id: "report-1", targetType: "MARKETPLACE", targetId: "listing-1", reason: "SPAM", detail: null, status: "OPEN", createdAt: "2026-12-30T09:00:00Z", openReports: 1, target: { title: "광고 글", excerpt: "본문", authorMemberId: "member-9", authorNickname: "두부네", path: null, visible: true } };
    const sent = open("/admin/reports/report-1", (path) => path.endsWith("/api/admin/reports/report-1") ? report : path.endsWith("/content/MARKETPLACE/listing-1/visibility") ? {} : path.endsWith("/api/reports/bulk") ? { updated: 1, status: "REVIEWED" } : undefined);

    expect(await screen.findByRole("link", { name: "신고된 글 보기" })).toHaveAttribute("href", "/marketplace/listing-1");
    fireEvent.click(screen.getByRole("button", { name: "숨기고 처리 완료" }));

    expect(await screen.findByText(/신고 1건을 처리했습니다/)).toBeInTheDocument();
    expect(sent("/visibility")).toEqual({ visible: false, reason: "광고·도배" });
    expect(sent("/api/reports/bulk")).toEqual({ ids: ["report-1"], status: "REVIEWED" });
  });

  it("shows a reported comment and deletes it from the report", async () => {
    let visible = true;
    const sent: unknown[] = [];
    open("/admin/reports/report-1", (path, init) => {
      if (path.endsWith("/api/admin/comments/comment-1/moderation")) {
        visible = false;
        sent.push(JSON.parse(String(init?.body)));
        return {};
      }
      if (path.endsWith("/api/reports/bulk")) return { updated: 1, status: "REVIEWED" };
      if (path.endsWith("/api/admin/reports/report-1")) return {
        id: "report-1", targetType: "COMMENT", targetId: "comment-1", reason: "ABUSE", detail: null, status: visible ? "OPEN" : "REVIEWED", createdAt: "2026-12-30T09:00:00Z", openReports: 2,
        target: { title: null, excerpt: "나쁜 말", authorMemberId: "member-9", authorNickname: "두부네", path: "/posts/post-1#comments", visible },
      };
    });

    expect(await screen.findByText("나쁜 말")).toBeInTheDocument();
    expect(screen.getByText("처리 안 된 신고 2건")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "두부네" })).toHaveAttribute("href", "/admin/members/member-9");
    expect(screen.getByRole("link", { name: "신고된 댓글 보기" })).toHaveAttribute("href", "/posts/post-1#comments");
    expect(screen.getByLabelText(/숨기는 사유/)).toHaveValue("욕설·괴롭힘");
    fireEvent.change(screen.getByLabelText(/숨기는 사유/), { target: { value: "반복해서 욕설을 했습니다" } });
    fireEvent.click(screen.getByRole("button", { name: "숨기고 처리 완료" }));

    expect(await screen.findByText("이미 숨김")).toBeInTheDocument();
    expect(screen.getByText(/신고 1건을 처리했습니다/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "숨기고 처리 완료" })).not.toBeInTheDocument();
    expect(sent).toEqual([{ action: "DELETE", reason: "반복해서 욕설을 했습니다" }]);
  });

  it("closes only the chosen reports in one request", async () => {
    let open_ = ["report-1", "report-2", "report-3"];
    const sent = open("/admin/reports", (path, init) => {
      if (path.endsWith("/api/reports/bulk") && init?.method === "PATCH") {
        open_ = ["report-3"];
        return { updated: 2, status: "REJECTED" };
      }
      if (path.includes("/api/admin/reports?")) {
        const rows = open_.map((id) => ({ id, targetType: "PUBLICATION", targetId: "post-1", reason: "SPAM", detail: id, status: "OPEN", createdAt: "2026-12-30T09:00:00Z" }));
        return path.includes("cursor=") ? { items: rows.slice(2), nextCursor: null } : { items: rows.slice(0, 2), nextCursor: rows.length > 2 ? "next" : null };
      }
    });

    fireEvent.click(await screen.findByRole("button", { name: "더 보기" }));
    await waitFor(() => expect(screen.getAllByRole("checkbox", { name: /신고 선택/ })).toHaveLength(3));
    const boxes = screen.getAllByRole("checkbox", { name: /신고 선택/ });
    expect(screen.getByRole("button", { name: "선택한 신고 문제 없음" })).toBeDisabled();
    fireEvent.click(boxes[0]);
    fireEvent.click(boxes[1]);
    fireEvent.click(screen.getByRole("button", { name: "선택한 신고 문제 없음" }));

    expect(await screen.findByText("신고 2건을 문제 없음으로 끝냈습니다.")).toBeInTheDocument();
    expect(sent("/api/reports/bulk")).toEqual({ ids: ["report-1", "report-2"], status: "REJECTED" });
    await waitFor(() => expect(screen.getAllByRole("checkbox", { name: /신고 선택/ })).toHaveLength(1));
  });

  it("answers members and guests with an address, and mails a failed answer again", async () => {
    const inquiry = (id: string, memberId: string | null, answerable = true) => ({ id, memberId, answerable, replyStatus: null as string | null, memberNickname: memberId && "산책왕", answer: null, kind: "INQUIRY", title: `문의 ${id}`, body: "내용", status: "OPEN", createdAt: "2026-12-30T08:00:00Z" });
    const sent = open("/admin/corrections", (path, init) =>
      path.endsWith("/three/mail") ? { ...inquiry("three", null), status: "REVIEWED", answer: "메일 답변", replyStatus: "WAITING" }
        : init?.method === "PATCH" ? { ...inquiry("one", "member-1"), status: "REVIEWED", answer: "고쳤습니다" }
        : path.endsWith("/corrections") ? [inquiry("one", "member-1"), inquiry("two", null, false), { ...inquiry("three", null), status: "REVIEWED", answer: "메일 답변", replyStatus: "FAILED" }, inquiry("four", null)] : path.endsWith("/unread-count") ? { count: 3 } : []);
    const answers = await screen.findAllByLabelText("답변 (선택)");
    expect(answers).toHaveLength(1);
    expect(screen.getAllByLabelText("메일로 보낼 답변 (선택)")).toHaveLength(1);
    fireEvent.click(screen.getByRole("button", { name: "메일 다시 보내기" }));
    expect(await screen.findByText(/메일을 보내는 중/)).toBeInTheDocument();
    expect(await screen.findByRole("button", { name: "내 계정 읽지 않은 알림 3" })).toBeInTheDocument();
    fireEvent.change(answers[0], { target: { value: "고쳤습니다" } });
    fireEvent.click(screen.getAllByRole("button", { name: "처리 완료" })[0]);
    await waitFor(() => expect(screen.getAllByText("운영자 답변")).toHaveLength(2));
    expect(sent("/corrections/one")).toEqual({ status: "REVIEWED", answer: "고쳤습니다" });

    const confirm = vi.spyOn(window, "confirm").mockReturnValue(false);
    fireEvent.click(screen.getByRole("button", { name: "대기" }));
    expect(screen.queryByText("문의 three")).not.toBeInTheDocument();
    expect(screen.getByText("문의 one")).toBeInTheDocument();
    fireEvent.click(screen.getAllByRole("button", { name: "처리 완료" })[1]);
    expect(confirm).toHaveBeenCalledOnce();
    expect(sent("/corrections/four")).toBeNull();
  });

  it("takes down several new posts and comments and keeps the ones that failed", async () => {
    vi.spyOn(window, "confirm").mockReturnValue(true);
    const row = (id: string, kind: string) => ({ id, kind, authorMemberId: null, authorNickname: null, title: `새 글 ${id}`, path: "/posts/x", createdAt: "2026-12-30T08:00:00Z" });
    open("/admin/recent", (path, init) => {
      if (path.includes("/api/admin/recent")) return { items: [row("one", "GATHERING"), row("two", "COMMENT"), row("three", "PUBLICATION")], nextCursor: null };
      if (init?.method === "PATCH" || init?.method === "POST") return path.includes("/posts/three/") ? undefined : {};
      return [];
    });
    fireEvent.click(await screen.findByRole("checkbox", { name: /모두 선택/ }));
    fireEvent.change(screen.getByLabelText("숨기거나 삭제하는 사유"), { target: { value: "광고" } });
    fireEvent.click(screen.getByRole("button", { name: "선택한 것 숨기기" }));
    expect(await screen.findByText("2개를 숨겼습니다.")).toBeInTheDocument();
    expect(screen.queryByText("새 글 one")).not.toBeInTheDocument();
    expect(screen.getByRole("checkbox", { name: "새 글 three 선택" })).toBeChecked();
    vi.restoreAllMocks();
  });

  it("erases new posts and comments together, the comments first", async () => {
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(false);
    const erased: unknown[] = [];
    const row = (id: string, kind: string) => ({ id, kind, authorMemberId: null, authorNickname: null, title: `새 글 ${id}`, path: "/posts/x", createdAt: "2026-12-30T08:00:00Z" });
    open("/admin/recent", (path, init) => {
      if (path.includes("/api/admin/recent")) return { items: [row("one", "PUBLICATION"), row("two", "COMMENT"), row("kept", "GATHERING")], nextCursor: null };
      if (path.endsWith("/moderation/removals")) { erased.push(JSON.parse(String(init?.body))); return {}; }
      return [];
    });
    for (const id of ["one", "two"]) fireEvent.click(await screen.findByRole("checkbox", { name: `새 글 ${id} 선택` }));
    expect(screen.getByRole("button", { name: "선택한 것 삭제" })).toBeDisabled();
    fireEvent.change(screen.getByLabelText("숨기거나 삭제하는 사유"), { target: { value: "광고" } });
    fireEvent.click(screen.getByRole("button", { name: "선택한 것 삭제" }));
    expect(confirm).toHaveBeenCalledWith(expect.stringContaining("되돌릴 수 없습니다"));
    expect(erased).toEqual([]);
    confirm.mockReturnValue(true);
    fireEvent.click(screen.getByRole("button", { name: "선택한 것 삭제" }));
    expect(await screen.findByText("2개를 영구 삭제했습니다.")).toBeInTheDocument();
    expect(erased).toEqual([{ kind: "COMMENT", id: "two", reason: "광고" }, { kind: "PUBLICATION", id: "one", reason: "광고" }]);
    expect(screen.queryByText("새 글 one")).not.toBeInTheDocument();
    expect(screen.getByText("새 글 kept")).toBeInTheDocument();
  });

  it("names whose sign-in record it is and links to the member", async () => {
    const row = { memberId: "member-1", nickname: "두부네", moderator: false, action: "LOGIN_FAILED", createdAt: "2026-12-30T08:00:00Z", times: 3 };
    open("/admin/auth-audits", (path) => path.endsWith("/auth-audits") ? [row, { ...row, memberId: "moderator-id", nickname: "관리인", moderator: true }] : []);
    expect(await screen.findByRole("link", { name: "두부네" })).toHaveAttribute("href", "/admin/members/member-1");
    expect(screen.getByRole("link", { name: "관리인 (운영자)" })).toBeInTheDocument();
  });

  it("blocks the guest behind a post and tells when that is no longer possible", async () => {
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(true);
    const row = (id: string, authorMemberId: string | null) => ({ id, kind: "COMMENT", authorMemberId, authorNickname: "회원", title: `광고 ${id}`, path: "/posts/x", createdAt: "2026-12-30T08:00:00Z" });
    const blocked: unknown[] = [];
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const url = String(input);
      if (url.endsWith("/members/me")) return Promise.resolve(response({ id: "moderator-id", nickname: "운영자", role: "MODERATOR" }));
      if (url.endsWith("/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
      if (url.endsWith("/guest-blocks")) {
        const body = JSON.parse(String(init?.body)); blocked.push(body);
        return Promise.resolve(body.contentId === "one" ? new Response(null, { status: 204 }) : new Response(JSON.stringify({ code: "SENDER_UNKNOWN" }), { status: 409, headers: { "content-type": "application/problem+json" } }));
      }
      return Promise.resolve(response(url.includes("/api/admin/recent") ? { items: [row("one", null), row("two", null), row("three", "member-1")], nextCursor: null } : []));
    }));
    render(<MemoryRouter initialEntries={["/admin/recent"]}><App /></MemoryRouter>);
    fireEvent.click(await screen.findByRole("button", { name: "광고 one 쓴 비회원 막기" }));
    expect(await screen.findByText(/7일 동안 막았습니다/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "광고 two 쓴 비회원 막기" }));
    expect(await screen.findByText(/기록이 없어 막을 수 없습니다/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "광고 three 쓴 비회원 막기" })).not.toBeInTheDocument();
    expect(blocked).toEqual([{ kind: "COMMENT", contentId: "one" }, { kind: "COMMENT", contentId: "two" }]);
    confirm.mockRestore();
  });

  it("keeps a notice being written when the sign-in has ended", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const url = String(input);
      if (init?.method === "POST") return Promise.resolve(new Response("{}", { status: 401, headers: { "content-type": "application/json" } }));
      return Promise.resolve(response(url.endsWith("/members/me") ? { id: "moderator-id", nickname: "운영자", role: "MODERATOR" } : url.endsWith("/csrf") ? { token: "csrf-token" } : []));
    }));
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";
    const first = render(<MemoryRouter initialEntries={["/admin/notices"]}><App /></MemoryRouter>);
    fireEvent.change(await screen.findByLabelText("제목"), { target: { value: "점검 안내" } });
    fireEvent.change(screen.getByLabelText("내용"), { target: { value: "새벽에 멈춥니다" } });
    fireEvent.click(screen.getByRole("button", { name: "올리기" }));
    expect(await screen.findByRole("link", { name: "다시 로그인" })).toHaveAttribute("href", "/login?next=%2Fadmin%2Fnotices");
    first.unmount();

    render(<MemoryRouter initialEntries={["/admin/notices"]}><App /></MemoryRouter>);
    expect(await screen.findByLabelText("내용")).toHaveValue("새벽에 멈춥니다");
    localStorage.clear();
  });

  it("sends an operator without the second sign-in step to it", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => Promise.resolve(
      String(input).endsWith("/api/v1/members/me") ? response({ id: "moderator-id", nickname: "운영자", role: "MODERATOR" })
        : new Response("{}", { status: 403, headers: { "content-type": "application/json" } }),
    )));
    render(<MemoryRouter initialEntries={["/admin/members"]}><App /></MemoryRouter>);

    expect(await screen.findByRole("heading", { name: "운영자 추가 인증" })).toBeInTheDocument();
  });
});
