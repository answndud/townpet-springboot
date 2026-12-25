import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, expect, it, vi } from "vitest";
import AdminMemberActionPage from "./AdminMemberActionPage";

afterEach(() => vi.unstubAllGlobals());

it("sends each member action and explains why one was refused", async () => {
  const sent: string[] = [];
  let status = 200;
  vi.stubGlobal("fetch", vi.fn((input) => {
    const path = String(input);
    if (path.endsWith("/api/v1/auth/csrf")) {
      document.cookie = "XSRF-TOKEN=test-token";
      return Promise.resolve(new Response(JSON.stringify({ token: "test-token" }), { status: 200 }));
    }
    sent.push(path);
    return Promise.resolve(new Response(JSON.stringify({}), { status }));
  }));
  render(<MemoryRouter><AdminMemberActionPage /></MemoryRouter>);

  fireEvent.change(screen.getByLabelText("회원 ID"), { target: { value: "member-1" } });
  fireEvent.click(screen.getByRole("button", { name: "제재 해제" }));
  expect(await screen.findByText("회원 운영 조치를 완료했습니다.")).toBeInTheDocument();
  expect(sent).toEqual([expect.stringContaining("/api/admin/moderation/users/lift-sanction")]);

  status = 409;
  fireEvent.click(screen.getByRole("button", { name: "제재 해제" }));
  expect(await screen.findByRole("alert")).toHaveTextContent("제재 중인 회원이 아닙니다.");

  status = 404;
  fireEvent.click(screen.getByRole("button", { name: "계정 제재" }));
  expect(await screen.findByText("회원을 찾을 수 없습니다.")).toBeInTheDocument();
  expect(sent.at(-1)).toContain("/api/admin/moderation/users/sanction");
});
