import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, expect, it, vi } from "vitest";
import AdminMemberPage from "./AdminMemberPage";

afterEach(() => vi.unstubAllGlobals());

it("sends each member action and explains why one was refused", async () => {
  const sent: Array<[string, unknown]> = [];
  let status = 200;
  const member = { id: "member-1", nickname: "보리", email: "bori@example.com", role: "MEMBER", joinedAt: "2026-12-01T00:00:00Z", suspended: false, suspendedUntil: null, suspensionReason: null };
  vi.stubGlobal("fetch", vi.fn((input, init) => {
    const path = String(input);
    if (path.endsWith("/api/v1/auth/csrf")) {
      document.cookie = "XSRF-TOKEN=test-token";
      return Promise.resolve(new Response(JSON.stringify({ token: "test-token" }), { status: 200 }));
    }
    if (path.endsWith("/api/admin/members/member-1")) {
      return Promise.resolve(new Response(JSON.stringify({ member, posts: [], reports: [], actions: [{ id: "a1", targetType: "MEMBER", action: "SUSPEND_7_DAYS", reason: "도배", createdAt: "2026-12-02T00:00:00Z" }] }), { status: 200 }));
    }
    sent.push([path, JSON.parse(init.body)]);
    member.suspended = true;
    return Promise.resolve(new Response(JSON.stringify({}), { status }));
  }));
  render(<MemoryRouter initialEntries={["/admin/members/member-1"]}><Routes><Route path="/admin/members/:memberId" element={<AdminMemberPage />} /></Routes></MemoryRouter>);

  expect(await screen.findByText("7일 정지")).toBeInTheDocument();
  expect(screen.getByRole("button", { name: "이용 정지" })).toBeDisabled();
  expect(screen.queryByRole("button", { name: "정지 해제" })).not.toBeInTheDocument();
  fireEvent.change(screen.getByLabelText("사유"), { target: { value: "광고" } });
  fireEvent.change(screen.getByLabelText("정지 기간"), { target: { value: "30" } });
  fireEvent.click(screen.getByRole("button", { name: "이용 정지" }));
  expect(await screen.findByText("회원 운영 조치를 완료했습니다.")).toBeInTheDocument();
  expect(sent).toEqual([[expect.stringContaining("/api/admin/moderation/users/sanction"), { memberId: "member-1", reason: "광고", days: 30 }]]);

  fireEvent.click(screen.getByRole("checkbox", { name: "정지할 때 쓴 글과 댓글도 모두 숨기기" }));
  const confirm = vi.spyOn(window, "confirm").mockReturnValueOnce(false).mockReturnValue(true);
  fireEvent.click(screen.getByRole("button", { name: "이용 정지" }));
  expect(confirm).toHaveBeenCalledWith("이 회원을 30일 동안 정지하고 글과 댓글을 모두 숨길까요?");
  expect(sent).toHaveLength(1);
  fireEvent.click(screen.getByRole("button", { name: "이용 정지" }));
  await waitFor(() => expect(sent.slice(1).map(([path]) => path.split("/").pop())).toEqual(["sanction", "hide-content"]));
  expect(await screen.findByText("회원 운영 조치를 완료했습니다.")).toBeInTheDocument();

  status = 409;
  fireEvent.click(await screen.findByRole("button", { name: "정지 해제" }));
  expect(await screen.findByRole("alert")).toHaveTextContent("정지 중인 회원이 아닙니다.");

  status = 404;
  fireEvent.click(screen.getByRole("button", { name: "이용 정지" }));
  expect(await screen.findByText("회원을 찾을 수 없습니다.")).toBeInTheDocument();
});
