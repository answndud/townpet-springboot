/** What the author reads when a report is settled without other words. */
export const HIDE_REASONS: Record<string, string> = { SPAM: "광고·도배", ABUSE: "욕설·괴롭힘", PRIVACY: "개인정보 노출", ILLEGAL: "불법 정보", OTHER: "운영 원칙에 맞지 않는 내용" };

/** Also asks whether to go on; null when the moderator does not. */
export function askHideReason(what: string): string | null {
  const typed = window.prompt(`이 ${what} 숨길까요? 목록과 검색에서 바로 사라집니다. 아래 사유는 작성자에게 그대로 보입니다.`, HIDE_REASONS.OTHER);
  return typed === null ? null : typed.trim().slice(0, 500) || HIDE_REASONS.OTHER;
}
