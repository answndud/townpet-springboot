import { useEffect, type ReactNode } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { ApiError } from "../api/client";
import { BoardHeading } from "./BoardPage";

export default function AdminPage({ title, note, action, error, notice, back = { label: "운영 콘솔", href: "/admin" }, children }: {
  title: ReactNode; note?: ReactNode; action?: ReactNode; error?: ReactNode; notice?: string | null; back?: { label: string; href: string } | null; children: ReactNode;
}) {
  return (
    <main className="page admin-page">
      {back ? <Link className="post-board" to={back.href}>{back.label}</Link> : null}
      <BoardHeading title={title} note={note}>{action}</BoardHeading>
      {error ? <p className="form-error" role="alert">{error}</p> : null}
      {notice ? <p className="action-notice start" role="status">{notice}</p> : null}
      {children}
    </main>
  );
}

/** Where an operator signs in again: 403 means that only the second step is missing. */
export function moderatorSignIn(error: unknown, here: string): string | null {
  if (!(error instanceof ApiError) || ![401, 403].includes(error.status)) return null;
  const next = encodeURIComponent(here);
  return error.status === 403 ? `/admin/mfa?next=${next}` : `/login?next=${next}`;
}

export function useModeratorRedirect(error: unknown) {
  const navigate = useNavigate();
  const { pathname, search } = useLocation();
  useEffect(() => {
    const path = moderatorSignIn(error, pathname + search);
    if (path) navigate(path, { replace: true });
    // Only a new error sends the operator away, not the change of address that follows.
  }, [navigate, error]);
}

/** Says what went wrong with a change, and after an ended sign-in where to sign in and come back. */
export function useSaveFailure() {
  const { pathname, search } = useLocation();
  return (error: unknown, message: string): ReactNode => {
    const path = moderatorSignIn(error, pathname + search);
    if (!path) return message;
    return <>운영자 로그인 시간이 끝나 저장하지 못했습니다. <Link to={path}>다시 로그인</Link>하면 이 화면으로 돌아옵니다.</>;
  };
}

const TARGETS: Record<string, string> = {
  MARKETPLACE: "거래 글", ADOPTION: "입양 글", LOST_FOUND: "분실 글", SIGHTING: "목격 제보", GATHERING: "모임", CARE_REQUEST: "돌봄 요청", VOLUNTEER: "봉사 기회",
  PUBLICATION: "게시글", COMMENT: "댓글", MEMBER: "회원", HOSPITAL_REVIEW: "병원 리뷰", CARE_FEEDBACK: "돌봄 후기", CARE_ASSIGNMENT: "돌봄", REPORT: "신고", POSTING_SWITCH: "쓰기 설정", POPULAR_THRESHOLD: "인기글 기준", BANNED_WORD: "금칙어", POLICY: "정책 문서",
};
const ACTIONS: Record<string, string> = {
  CHANGE: "변경", SEARCHED: "검색", WORD_ADDED: "추가", WORD_REMOVED: "삭제", POLICY_SAVED: "초안 저장", POLICY_PUBLISHED: "공개", GUEST_BLOCKED: "쓴 비회원 막기", GUEST_UNBLOCKED: "쓴 비회원 풀기",
  HIDE: "숨김", ERASE: "영구 삭제", HIDE_DELETED: "삭제된 글 숨김", MAKE_VISIBLE: "다시 공개", COMMENT_DELETED: "숨김", COMMENT_RESTORED: "다시 공개",
  HIDE_CONTENT: "콘텐츠 숨김", RESTORE_CONTENT: "콘텐츠 복구", SANCTION: "영구 정지", LIFT_SANCTION: "정지 해제", WARN: "경고", RESET_NICKNAME: "닉네임 초기화", RESET_BIO: "소개 초기화",
  SIGN_UP_OFF: "회원가입 끔", SIGN_UP_ON: "회원가입 켬", MEMBER_WRITING_OFF: "회원 글쓰기 끔", MEMBER_WRITING_ON: "회원 글쓰기 켬",
  GUEST_POSTS_OFF: "비회원 글쓰기 끔", GUEST_POSTS_ON: "비회원 글쓰기 켬", GUEST_COMMENTS_OFF: "비회원 댓글 끔", GUEST_COMMENTS_ON: "비회원 댓글 켬",
};
export const actionLabel = (action: string) => ACTIONS[action] ?? action.replace(/^SUSPEND_(\d+)_DAYS$/, "$1일 정지");
export const targetLabel = (type: string) => TARGETS[type] ?? type;

const STATES: Record<string, string> = { OPEN: "대기", REVIEWED: "처리 완료", REJECTED: "문제 없음", DISMISSED: "문제 없음" };

export function ReviewState({ status, rejected }: { status: string; rejected?: string }) {
  return <strong className={status === "OPEN" ? "state-label" : "state-label ended"}>{status === "REJECTED" && rejected ? rejected : STATES[status] ?? status}</strong>;
}
