import { ApiError } from "../api/client";
import { EXAMPLE_NOTICE } from "../components/ExampleMark";

const MESSAGES: Record<string, string> = {
  EXAMPLE_POST: EXAMPLE_NOTICE,
  SEEN_IN_FUTURE: "본 시각이 지금보다 늦습니다. 시각을 확인해 주세요.",
  BANNED_WORD: "쓸 수 없는 단어가 들어 있습니다. 내용을 고친 뒤 다시 올려 주세요.",
  TOO_MANY_LINKS: "링크는 한 개까지만 넣을 수 있습니다. 가입한 지 7일이 지나면 제한이 없어집니다.",
  GUEST_WRITING_OFF: "지금은 비회원 글과 댓글을 받지 않습니다. 로그인하면 쓸 수 있습니다.",
};

export function isExamplePost(error: unknown): boolean {
  return error instanceof ApiError && error.problem.code === "EXAMPLE_POST";
}

/** Why the server refused a text, or the page's own message when it was something else. */
export function postingError(error: unknown, fallback: string): string {
  if (!(error instanceof ApiError)) return fallback;
  if (error.status === 429) return "짧은 시간에 너무 많이 올렸습니다. 잠시 후 다시 시도해 주세요.";
  return MESSAGES[error.problem.code ?? ""] ?? fallback;
}

/** The same for a saved edit, where a conflict means the post changed or can no longer be edited. */
export function editingError(error: unknown, fallback: string): string {
  if (error instanceof ApiError && error.status === 409) return "그사이 글이 바뀌었거나 더는 고칠 수 없는 글입니다. 새로고침해서 확인해 주세요.";
  return postingError(error, fallback);
}
