import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";

const requestId = "0198f342-13d7-7000-8000-000000000501";
const ownerId = "00000000-0000-4000-8000-000000000201";
const caregiverId = "00000000-0000-4000-8000-000000000202";
const detailPath = `/api/v1/care/requests/${requestId}`;
const at = "2026-08-10T09:00:00Z";

function response(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function deferred() {
  let resolve!: (value: Response) => void;
  const promise = new Promise<Response>((done) => { resolve = done; });
  return { promise, resolve };
}

function careRequest(status = "OPEN") {
  return { id: requestId, requesterMemberId: ownerId, title: "주말 고양이 돌봄", description: "사료 급여", location: "마포구", startsAt: "2099-01-01T00:00:00Z", endsAt: "2099-01-02T00:00:00Z", rewardHint: null, status, createdAt: at, updatedAt: at, version: 0 };
}
function careApplication(status = "PENDING") {
  return { id: "application-1", requestId, applicantMemberId: caregiverId, applicantNickname: "돌보미", message: "가능합니다", status, createdAt: at, updatedAt: at, version: 3 };
}
function careAssignment(status = "MATCHED", version = 0) {
  return { id: "assignment-1", requestId, caregiverMemberId: caregiverId, status, createdAt: at, updatedAt: at, version };
}
function member(id: string, role = "MEMBER") {
  return { id, role, nickname: "보호자", pets: [] };
}

type Handler = (init?: RequestInit) => Response | Promise<Response>;

function openDetail(handlers: Record<string, Handler>) {
  const calls: string[] = [];
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
    const key = `${init?.method ?? "GET"} ${new URL(String(input), "http://localhost").pathname}`;
    calls.push(key);
    if (key === "GET /api/v1/auth/csrf") return Promise.resolve(response({ token: "csrf" }));
    return Promise.resolve(handlers[key]?.(init) ?? response({}, 404));
  }));
  render(<MemoryRouter initialEntries={[`/care/${requestId}`]}><App /></MemoryRouter>);
  return { count: (key: string) => calls.filter((call) => call === key).length };
}

afterEach(() => vi.unstubAllGlobals());

describe("Care detail journeys", () => {
  it.each(["OPEN", "MATCHED"])("shows a guest the %s request without asking for the assignment", async (status) => {
    const me = deferred();
    const { count } = openDetail({
      "GET /api/v1/members/me": () => me.promise,
      [`GET ${detailPath}`]: () => response(careRequest(status)),
    });

    expect(await screen.findByRole("heading", { name: "주말 고양이 돌봄" })).toBeInTheDocument();
    const loginLink = () => document.querySelector(`a[href="/login?next=/care/${requestId}"].button-primary`);
    expect(loginLink()).toBeNull();

    me.resolve(response({}, 401));
    if (status === "OPEN") await waitFor(() => expect(loginLink()).not.toBeNull());
    else await screen.findAllByRole("link", { name: "로그인" });
    expect(count(`GET ${detailPath}`)).toBe(1);
    expect(count(`GET ${detailPath}/assignment`)).toBe(0);
    expect(count(`GET ${detailPath}/applications`)).toBe(0);
  });

  it("loads the detail once for a member whose session resolves after it", async () => {
    const me = deferred();
    const { count } = openDetail({
      "GET /api/v1/members/me": () => me.promise,
      [`GET ${detailPath}`]: () => response(careRequest()),
    });

    await screen.findByRole("heading", { name: "주말 고양이 돌봄" });
    me.resolve(response(member(caregiverId)));
    expect(await screen.findByLabelText("지원 메시지")).toBeInTheDocument();
    expect(count(`GET ${detailPath}`)).toBe(1);
    expect(count(`GET ${detailPath}/assignment`)).toBe(0);
  });

  it.each([
    [ownerId, "CANCELLED_BY_REQUESTER"],
    [caregiverId, "CANCELLED_BY_CAREGIVER"],
  ])("lets %s cancel the assignment only after confirming", async (id, expected) => {
    const confirm = vi.fn().mockReturnValueOnce(false).mockReturnValue(true);
    vi.stubGlobal("confirm", confirm);
    const sent: unknown[] = [];
    openDetail({
      "GET /api/v1/members/me": () => response(member(id)),
      [`GET ${detailPath}`]: () => response(careRequest("MATCHED")),
      [`GET ${detailPath}/assignment`]: () => response(careAssignment("IN_PROGRESS", 4)),
      [`GET ${detailPath}/applications`]: () => response([]),
      "PATCH /api/v1/care/assignments/assignment-1/status": (init) => {
        sent.push(JSON.parse(String(init?.body)));
        return response(careAssignment(expected, 5));
      },
    });

    const cancel = await screen.findByRole("button", { name: "돌봄 취소" });
    expect(screen.getByText("돌봄이 시작된 뒤에 완료로 표시할 수 있습니다.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "완료 처리" })).not.toBeInTheDocument();
    fireEvent.click(cancel);
    expect(confirm).toHaveBeenCalledTimes(1);
    fireEvent.click(cancel);
    await waitFor(() => expect(sent).toEqual([{ status: expected, version: 4 }]));
  });

  it("keeps what was typed in the contact note when the other member saved first", async () => {
    const memo = (body: string, version: number) => ({ partnerNickname: "돌보미", body, writtenByMe: false, updatedAt: version ? at : null, version });
    const path = "/api/v1/contact-memos/CARE/assignment-1";
    const sent: unknown[] = [];
    let current = memo("", 0);
    openDetail({
      "GET /api/v1/members/me": () => response(member(ownerId)),
      [`GET ${detailPath}`]: () => response(careRequest("MATCHED")),
      [`GET ${detailPath}/assignment`]: () => response(careAssignment("MATCHED")),
      [`GET ${detailPath}/applications`]: () => response([]),
      [`GET ${path}`]: () => response(current),
      [`PUT ${path}`]: (init) => {
        sent.push(JSON.parse(String(init?.body)));
        if (sent.length === 1) { current = memo("정문에서 만나요", 1); return response({ code: "CONTACT_MEMO_CONFLICT" }, 409); }
        return response(memo("후문에서 만나요", 2));
      },
    });

    fireEvent.click(await screen.findByRole("button", { name: "메모 쓰기" }));
    fireEvent.change(screen.getByLabelText("메모"), { target: { value: "후문에서 만나요" } });
    fireEvent.click(screen.getByRole("button", { name: "메모 저장" }));
    expect(await screen.findByText("정문에서 만나요")).toBeInTheDocument();
    expect(screen.getByLabelText("메모")).toHaveValue("후문에서 만나요");
    fireEvent.click(screen.getByRole("button", { name: "메모 저장" }));
    await waitFor(() => expect(screen.queryByLabelText("메모")).not.toBeInTheDocument());
    expect(screen.getByText("후문에서 만나요")).toBeInTheDocument();
    expect(sent).toEqual([{ body: "후문에서 만나요", version: 0 }, { body: "후문에서 만나요", version: 1 }]);
  });

  it("lets the owner move or cancel a request whose start has passed", async () => {
    openDetail({
      "GET /api/v1/members/me": () => response(member(ownerId)),
      [`GET ${detailPath}`]: () => response({ ...careRequest(), startsAt: at }),
      [`GET ${detailPath}/applications`]: () => response([]),
    });

    expect(await screen.findByText(/날짜를 고치면 다시 모집합니다/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "수정" })).toHaveAttribute("href", `/care/${requestId}/edit`);
    expect(screen.getByRole("button", { name: "요청 취소" })).toBeInTheDocument();
  });

  it("does not ask for the assignment as a moderator", async () => {
    const me = deferred();
    const { count } = openDetail({
      "GET /api/v1/members/me": () => me.promise,
      [`GET ${detailPath}`]: () => response(careRequest("MATCHED")),
    });

    await screen.findByRole("heading", { name: "주말 고양이 돌봄" });
    me.resolve(response(member(caregiverId, "MODERATOR")));
    await waitFor(() => expect(screen.queryByRole("link", { name: "로그인" })).not.toBeInTheDocument());
    expect(count(`GET ${detailPath}`)).toBe(1);
    expect(count(`GET ${detailPath}/assignment`)).toBe(0);
  });

  it("tells the owner that applications are loading instead of showing none", async () => {
    const applications = deferred();
    openDetail({
      "GET /api/v1/members/me": () => response(member(ownerId)),
      [`GET ${detailPath}`]: () => response(careRequest()),
      [`GET ${detailPath}/applications`]: () => applications.promise,
    });

    expect(await screen.findByText("지원자를 불러오는 중...")).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: /지원자 \d+명/ })).not.toBeInTheDocument();
    applications.resolve(response([careApplication()]));
    expect(await screen.findByRole("heading", { name: "지원자 1명" })).toBeInTheDocument();
    expect(screen.queryByText("지원자를 불러오는 중...")).not.toBeInTheDocument();
  });

  it("lets the requester decline an applicant and cancel the open request", async () => {
    vi.stubGlobal("confirm", vi.fn().mockReturnValue(true));
    const sent: unknown[] = [];
    let application = careApplication();
    openDetail({
      "GET /api/v1/members/me": () => response(member(ownerId)),
      [`GET ${detailPath}`]: () => response(careRequest()),
      [`GET ${detailPath}/applications`]: () => response([application]),
      [`PATCH ${detailPath}/applications/application-1`]: (init) => {
        sent.push(JSON.parse(String(init?.body)));
        application = careApplication("DECLINED");
        return response(application);
      },
      [`PATCH ${detailPath}/cancel`]: (init) => {
        sent.push(JSON.parse(String(init?.body)));
        return response(careRequest("CANCELLED"));
      },
    });

    expect(await screen.findByRole("link", { name: "돌보미" })).toHaveAttribute("href", `/members/${caregiverId}`);
    vi.stubGlobal("confirm", () => false);
    fireEvent.click(screen.getByRole("button", { name: "거절" }));
    expect(screen.getByRole("button", { name: "거절" })).toBeEnabled();
    vi.stubGlobal("confirm", () => true);
    fireEvent.click(screen.getByRole("button", { name: "거절" }));
    expect(await screen.findByText("거절함")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "거절" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "요청 취소" }));
    await waitFor(() => expect(sent).toEqual([{ status: "DECLINED", version: 3 }, { version: 0 }]));
  });

  it("reloads the assignment after accepting and after each transition", async () => {
    let request = careRequest();
    let application = careApplication();
    let assignment: ReturnType<typeof careAssignment> | null = null;
    const sentVersions: number[] = [];
    const { count } = openDetail({
      "GET /api/v1/members/me": () => response(member(ownerId)),
      [`GET ${detailPath}`]: () => response(request),
      [`GET ${detailPath}/applications`]: () => response([application]),
      [`GET ${detailPath}/assignment`]: () => assignment ? response(assignment) : response({}, 404),
      [`POST ${detailPath}/applications/application-1/accept`]: () => {
        request = { ...careRequest("MATCHED"), startsAt: at };
        application = careApplication("ACCEPTED");
        assignment = careAssignment();
        return response(assignment);
      },
      "PATCH /api/v1/care/assignments/assignment-1/status": (init) => {
        const body = JSON.parse(String(init?.body)) as { status: string; version: number };
        sentVersions.push(body.version);
        if (body.version !== assignment?.version) return response({}, 409);
        assignment = careAssignment(body.status, body.version + 1);
        return response(assignment);
      },
    });

    vi.stubGlobal("confirm", () => true);
    fireEvent.click(await screen.findByRole("button", { name: "수락" }));
    fireEvent.click(await screen.findByRole("button", { name: "완료 처리" }));
    expect(await screen.findByRole("button", { name: "후기 쓰기" })).toBeInTheDocument();

    expect(screen.getByText("완료", { selector: ".state-label.ended" })).toBeInTheDocument();
    expect(sentVersions).toEqual([0]);
    expect(count(`GET ${detailPath}/assignment`)).toBe(2);
    expect(count(`GET ${detailPath}/applications`)).toBe(3);
    expect(screen.getByText("수락함")).toBeInTheDocument();
  });

  it("shows the applicant their own application instead of the form until they take it back", async () => {
    vi.stubGlobal("confirm", vi.fn().mockReturnValue(true));
    let own: ReturnType<typeof careApplication> | null = null;
    openDetail({
      "GET /api/v1/members/me": () => response(member(caregiverId)),
      [`GET ${detailPath}`]: () => response(careRequest()),
      [`GET ${detailPath}/applications/me`]: () => own ? response(own) : new Response(null, { status: 204 }),
      [`POST ${detailPath}/applications`]: () => { own = careApplication(); return response(own, 201); },
      [`DELETE ${detailPath}/applications/me`]: () => { own = careApplication("WITHDRAWN"); return new Response(null, { status: 204 }); },
    });

    fireEvent.change(await screen.findByLabelText("지원 메시지"), { target: { value: "가능합니다" } });
    fireEvent.click(screen.getByRole("button", { name: "지원 보내기" }));
    expect(await screen.findByText("답변 대기")).toBeInTheDocument();
    expect(screen.queryByLabelText("지원 메시지")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "신청 취소" }));
    expect(await screen.findByLabelText("지원 메시지")).toBeInTheDocument();
  });

  it("shows both people the feedback and asks for it only once", async () => {
    openDetail({
      "GET /api/v1/members/me": () => response(member(caregiverId)),
      [`GET ${detailPath}`]: () => response(careRequest("MATCHED")),
      [`GET ${detailPath}/assignment`]: () => response(careAssignment("COMPLETED", 2)),
      "GET /api/v1/care/assignments/assignment-1/feedback": () => response([
        { id: "f1", authorMemberId: ownerId, body: "고맙습니다", createdAt: at },
        { id: "f2", authorMemberId: caregiverId, body: "순한 고양이였어요", createdAt: at },
      ]),
    });

    expect(await screen.findByText("고맙습니다")).toBeInTheDocument();
    expect(screen.getByText("순한 고양이였어요")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "후기 쓰기" })).not.toBeInTheDocument();
  });
});
