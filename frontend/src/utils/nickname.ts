import { ApiError } from "../api/client";

export const NICKNAME = /^[가-힣A-Za-z0-9_]{2,20}$/;
export const NICKNAME_RULE = "닉네임은 한글, 영문, 숫자, 밑줄(_)로 2자에서 20자까지 쓸 수 있습니다.";

export function nicknameError(error: unknown): string | null {
  const code = error instanceof ApiError ? error.problem.code : null;
  if (code === "NICKNAME_TAKEN") return "이미 쓰고 있는 닉네임입니다. 다른 닉네임을 입력해 주세요.";
  if (code === "NICKNAME_NOT_ALLOWED") return "쓸 수 없는 닉네임입니다. 다른 닉네임을 입력해 주세요.";
  if (code === "NICKNAME_CHANGED_RECENTLY") return "닉네임은 30일에 한 번만 바꿀 수 있습니다.";
  if (code === "MEMBER_WRITING_OFF") return "운영자가 문제를 확인하는 동안 닉네임을 바꿀 수 없습니다.";
  return null;
}
