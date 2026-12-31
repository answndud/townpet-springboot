import { fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, test, vi } from "vitest";
import PasswordForm from "./PasswordForm";
import { ApiError, authApi } from "./api/client";

afterEach(() => vi.restoreAllMocks());

function fill(label: string, value: string) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } });
}

test("an operator changes the password with a code from the app", async () => {
  const change = vi.spyOn(authApi, "changeModeratorPassword")
    .mockRejectedValueOnce(new ApiError(400, { code: "MFA_CODE_INVALID" } as never))
    .mockResolvedValueOnce(undefined);
  render(<PasswordForm moderator />);
  const submit = () => fireEvent.click(screen.getByRole("button", { name: "비밀번호 변경" }));
  fill("현재 비밀번호", "the old password");
  fill("새 비밀번호", "Short-pass-1");
  fill("새 비밀번호 확인", "Short-pass-1");
  fill("인증 앱 코드", "12345");
  submit();
  expect(screen.getByRole("alert")).toHaveTextContent("16자 이상");

  fill("새 비밀번호", "a much longer password");
  fill("새 비밀번호 확인", "a much longer password");
  submit();
  expect(screen.getByRole("alert")).toHaveTextContent("숫자 6자리");
  expect(change).not.toHaveBeenCalled();

  fill("인증 앱 코드", "123456");
  submit();
  expect(await screen.findByText(/인증 코드가 맞지 않습니다/)).toBeInTheDocument();
  submit();
  expect(await screen.findByRole("status")).toHaveTextContent("비밀번호를 바꿨습니다.");
  expect(change).toHaveBeenLastCalledWith("the old password", "a much longer password", "123456");
});
