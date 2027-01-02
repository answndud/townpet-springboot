import { DateInput } from "./components/Fields";
import { type FormEvent, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { adminModerationApi } from "./api/admin";
import { AdminComment, apiFetch } from "./api/client";
import AdminPage, { moderatorSignIn, useModeratorRedirect } from "./components/AdminPage";
import GuestBlockButton from "./components/GuestBlockButton";
import { ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type Filters = { text: string; publicationId: string; authorType: string; lifecycle: string; from: string; until: string };

const emptyFilters: Filters = { text: "", publicationId: "", authorType: "", lifecycle: "", from: "", until: "" };

function listUrl(filters: Filters) {
  const search = new URLSearchParams({ limit: "50" });
  if (filters.text.trim()) search.set("q", filters.text.trim());
  if (filters.publicationId.trim()) search.set("publicationId", filters.publicationId.trim());
  if (filters.authorType) search.set("authorType", filters.authorType);
  if (filters.lifecycle) search.set("lifecycle", filters.lifecycle);
  if (filters.from) search.set("from", new Date(filters.from).toISOString());
  if (filters.until) search.set("until", new Date(filters.until).toISOString());
  return `/api/admin/comments?${search}`;
}

export default function AdminCommentModerationPage() {
  const navigate = useNavigate();
  const [draft, setDraft] = useState<Filters>(emptyFilters);
  const [query, setQuery] = useState<Filters>(emptyFilters);
  const [reason, setReason] = useState("");
  const [pendingId, setPendingId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const requestUrl = listUrl(query);
  const { data: comments, error: requestError, loading, retry } = useAbortableRequest<AdminComment[]>(
    (signal) => apiFetch<AdminComment[]>(requestUrl, { signal }),
    [requestUrl],
  );

  useModeratorRedirect(requestError);

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setQuery(draft);
  }

  async function moderate(comment: AdminComment, action: "DELETE" | "RESTORE") {
    if (!reason.trim() || pendingId) return;
    setPendingId(comment.id);
    setActionError(null);
    setNotice(null);
    try {
      await adminModerationApi.moderateComment(comment.id, action, reason.trim());
      setNotice(action === "DELETE" ? "댓글을 숨겼습니다." : "댓글을 다시 공개했습니다.");
      retry();
    } catch (error) {
      const signIn = moderatorSignIn(error, "/admin/comments");
      if (signIn) navigate(signIn, { replace: true });
      else setActionError("댓글 상태를 바꾸지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setPendingId(null);
    }
  }

  const guestBlock = (comment: AdminComment) => comment.authorMemberId ? null : <GuestBlockButton kind="COMMENT" id={comment.id} onResult={(next, failed) => { setNotice(next); setActionError(failed); }} />;

  return (
    <AdminPage title="댓글 관리" error={actionError} notice={notice}>
      <form className="filter-form" aria-label="댓글 찾기" onSubmit={applyFilters}>
        <label className="filter-wide">댓글 내용이나 작성자 닉네임<input type="search" maxLength={80} value={draft.text} onChange={(event) => setDraft({ ...draft, text: event.target.value })} /></label>
        <label className="filter-wide">글 ID<input value={draft.publicationId} onChange={(event) => setDraft({ ...draft, publicationId: event.target.value })} inputMode="text" /></label>
        <label>작성자 유형<select value={draft.authorType} onChange={(event) => setDraft({ ...draft, authorType: event.target.value })}><option value="">전체</option><option value="MEMBER">회원</option><option value="GUEST">비회원</option></select></label>
        <label>상태<select value={draft.lifecycle} onChange={(event) => setDraft({ ...draft, lifecycle: event.target.value })}><option value="">전체</option><option value="ACTIVE">공개</option><option value="DELETED">작성자 삭제</option><option value="MODERATOR_DELETED">운영자가 숨김</option></select></label>
        <label>작성 시작<DateInput type="datetime-local" value={draft.from} onChange={(event) => setDraft({ ...draft, from: event.target.value })} /></label>
        <label>작성 종료<DateInput type="datetime-local" value={draft.until} onChange={(event) => setDraft({ ...draft, until: event.target.value })} /></label>
        <button className="button button-primary" type="submit">검색</button>
        <button className="button button-soft" type="button" onClick={() => { setDraft(emptyFilters); setQuery(emptyFilters); }}>초기화</button>
      </form>
      <div className="form-box board-form">
        <label>운영 조치 사유<input value={reason} onChange={(event) => setReason(event.target.value)} maxLength={500} required aria-describedby="moderation-reason-help" /></label>
        <p className="field-help" id="moderation-reason-help">사유를 적어야 버튼을 누를 수 있습니다. 숨긴 사유는 작성자에게 그대로 보입니다.</p>
      </div>
      <section className="ruled-list" aria-label="댓글 목록" aria-busy={loading}>
        <ListState loading={loading} loadingText="댓글을 불러오는 중..." error={requestError ? "댓글을 불러오지 못했습니다." : null} onRetry={retry} empty={comments?.length ? null : "댓글 없음"}>
          <ul className="entry-list compact-rows side-actions">
            {(comments ?? []).map((comment) => (
              <li key={comment.id}>
                <p className="entry-meta">
                  <strong className={comment.lifecycle === "ACTIVE" ? "state-label" : "state-label ended"}>{comment.lifecycle === "ACTIVE" ? "공개" : comment.lifecycle === "DELETED" ? "작성자 삭제" : "운영자가 숨김"}</strong>
                  <span>{comment.authorMemberId ? <Link to={`/admin/members/${comment.authorMemberId}`}>{comment.authorNickname ?? "회원"}</Link> : "비회원"} {comment.parentCommentId ? "답글" : "댓글"}</span>
                  <time dateTime={comment.createdAt}>{formatDateTime(comment.createdAt)}</time>
                  <Link to={`${comment.path}#comments`}>게시글 보기</Link>
                </p>
                <p className="entry-body">{comment.body}</p>
                {comment.lifecycle === "ACTIVE" ? <div className="entry-actions">{guestBlock(comment)}<button className="button button-danger" type="button" disabled={!reason.trim() || Boolean(pendingId)} onClick={() => void moderate(comment, "DELETE")}>{pendingId === comment.id ? "처리 중..." : "숨기기"}</button></div> : null}
                {comment.lifecycle === "MODERATOR_DELETED" ? <div className="entry-actions">{guestBlock(comment)}<button className="button button-soft" type="button" disabled={!reason.trim() || Boolean(pendingId)} onClick={() => void moderate(comment, "RESTORE")}>{pendingId === comment.id ? "처리 중..." : "다시 공개"}</button></div> : null}
              </li>
            ))}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
