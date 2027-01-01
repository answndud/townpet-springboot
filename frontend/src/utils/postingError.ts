import { ApiError } from "../api/client";
import { EDIT_CLOSED } from "./editWindow";

export const EXAMPLE_NOTICE = "예시로 올린 글이라 신청을 받지 않습니다.";

export const WRITING_OFF = "운영자가 문제를 확인하는 동안 글쓰기를 잠시 멈췄습니다. 글, 댓글, 신청, 사진을 올리거나 고칠 수 없고, 읽기와 신고는 그대로 됩니다.";

const MESSAGES: Record<string, string> = {
  EXAMPLE_POST: EXAMPLE_NOTICE,
  EDIT_WINDOW_CLOSED: EDIT_CLOSED,
  SEEN_IN_FUTURE: "본 시각이 지금보다 늦습니다. 시각을 확인해 주세요.",
  BANNED_WORD: "쓸 수 없는 단어가 들어 있습니다. 내용을 고친 뒤 다시 올려 주세요.",
  TOO_MANY_LINKS: "링크는 한 개까지만 넣을 수 있습니다. 가입한 지 7일이 지나면 제한이 없어집니다.",
  GUEST_WRITING_OFF: "지금은 비회원 글과 댓글을 받지 않습니다.",
  GUEST_BLOCKED: "운영자가 이 인터넷 주소에서 비회원이 글을 쓰지 못하게 막았습니다. 로그인하면 쓸 수 있습니다. 잘못 막혔다면 문의하기로 알려 주세요.",
  MEMBER_WRITING_OFF: WRITING_OFF,
  GATHERING_FULL: "그사이 모임 정원이 가득 찼습니다.",
  GATHERING_STARTED: "이미 시작한 모임입니다.",
  GATHERING_CANCELLED: "취소된 모임입니다.",
  REMOVED_FROM_GATHERING: "모임을 연 사람이 참여를 취소해 다시 참여할 수 없습니다.",
  SIGHTING_LIMIT: "같은 글에는 하루에 5번까지 제보할 수 있습니다. 먼저 보낸 제보를 고쳐 주세요.",
};

export function isExamplePost(error: unknown): boolean {
  return error instanceof ApiError && error.problem.code === "EXAMPLE_POST";
}

/** Why the server refused a text, or the page's own message when it was something else. */
export function postingError(error: unknown, fallback: string): string {
  // fetch rejects with a TypeError when the server cannot be reached.
  if (error instanceof TypeError || (error instanceof ApiError && [502, 503, 504].includes(error.status))) return "서버를 잠깐 점검하고 있습니다. 쓰던 글은 그대로 있으니 잠시 뒤 다시 저장해 주세요.";
  if (!(error instanceof ApiError)) return fallback;
  return MESSAGES[error.problem.code ?? ""] ?? (error.status === 429 ? "짧은 시간에 너무 많이 올렸습니다. 잠시 후 다시 시도해 주세요." : fallback);
}

/** The same for a saved edit, where a conflict means the post changed or can no longer be edited. */
export function editingError(error: unknown, fallback: string): string {
  if (error instanceof ApiError && error.problem.code === "CAPACITY_TAKEN") return `이미 ${error.problem.taken}명이 정해져 있어 정원을 그보다 적게 줄일 수 없습니다.`;
  if (error instanceof ApiError && error.status === 409) return "그사이 글이 바뀌었거나 더는 고칠 수 없는 글입니다. 새로고침해서 확인해 주세요.";
  return postingError(error, fallback);
}
