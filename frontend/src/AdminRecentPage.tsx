import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { adminModerationApi } from "./api/admin";
import { ApiError, apiFetch, type ContentKind } from "./api/client";
import AdminPage, { targetLabel, useModeratorRedirect } from "./components/AdminPage";
import GuestBlockButton from "./components/GuestBlockButton";
import { ListState, ListTabs } from "./components/BoardPage";
import { useLoadMore } from "./hooks/useLoadMore";
import { formatDateTime } from "./utils/date";

type Item = { kind: "PUBLICATION" | "COMMENT" | ContentKind; id: string; authorMemberId: string | null; authorNickname: string | null; title: string; path: string; createdAt: string };
const TABS = [["ALL", "전체"], ["POSTS", "글"], ["COMMENTS", "댓글"]] as const;

function takeDown(item: Item, reason: string): Promise<unknown> {
  if (item.kind === "COMMENT") return adminModerationApi.moderateComment(item.id, "DELETE", reason);
  if (item.kind === "PUBLICATION") return adminModerationApi.setPublicationVisibility(item.id, false, reason);
  return adminModerationApi.setContentVisibility(item.kind, item.id, false, reason);
}

export default function AdminRecentPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const show = TABS.find(([value]) => value === searchParams.get("show"))?.[0] ?? "ALL";
  const { items, error: requestError, loading, retry, more } = useLoadMore<Item>((cursor, signal) => apiFetch(`/api/admin/recent?show=${show}${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ""}`, { signal }), [show]);
  useModeratorRedirect(requestError);
  const [gone, setGone] = useState<string[]>([]);
  const [selected, setSelected] = useState<string[]>([]);
  const [reason, setReason] = useState("");
  const [progress, setProgress] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const shown = items.filter((item) => !gone.includes(item.id));

  async function run(erase: boolean) {
    // Comments first, because erasing a post takes its comments along.
    const chosen = shown.filter((item) => selected.includes(item.id)).sort((a, b) => Number(b.kind === "COMMENT") - Number(a.kind === "COMMENT"));
    if (!chosen.length || !reason.trim() || progress || !window.confirm(erase ? `선택한 ${chosen.length}개를 영구 삭제할까요? 글은 사진과 댓글까지 지워지고 되돌릴 수 없습니다.` : `선택한 ${chosen.length}개를 숨길까요?`)) return;
    setError(null); setNotice(null);
    const done: string[] = [];
    let reported = 0;
    // One after another: each one is recorded and its author is told, as when it is done by hand.
    for (const [index, item] of chosen.entries()) {
      setProgress(`${index + 1}/${chosen.length} 처리 중...`);
      try { await (erase ? adminModerationApi.erase(item.kind, item.id, reason.trim()) : takeDown(item, reason.trim())); done.push(item.id); } catch (failure) {
        if (failure instanceof ApiError && failure.problem.code === "OPEN_REPORT") reported += 1;
      }
    }
    setGone((current) => [...current, ...done]);
    setSelected((current) => current.filter((id) => !done.includes(id)));
    if (done.length) setNotice(`${done.length}개를 ${erase ? "영구 삭제했습니다" : "숨겼습니다"}.`);
    const failed = chosen.length - done.length - reported;
    setError([
      reported ? `${reported}개는 처리하지 않은 신고가 있어 삭제하지 않았습니다. 신고 처리에서 먼저 처리해 주세요.` : "",
      failed ? `${failed}개를 ${erase ? "삭제하지" : "숨기지"} 못했습니다. 이미 지워졌을 수 있으니 새로고침해서 확인해 주세요.` : "",
    ].filter(Boolean).join(" ") || null);
    setProgress(null);
  }

  return (
    <AdminPage title="새 글·댓글" note="모든 게시판에 올라온 글과 댓글입니다. 숨긴 글은 '숨긴 글'에서, 댓글은 '댓글 관리'에서 되돌릴 수 있습니다. 삭제하면 되돌릴 수 없습니다." error={error} notice={notice}>
      <ListTabs label="종류" tabs={TABS} value={show} onChange={(next) => { setSelected([]); setNotice(null); setError(null); setSearchParams(next === "ALL" ? {} : { show: next }); }} />
      <section aria-busy={loading}>
        <ListState loading={loading} error={requestError ? "글과 댓글을 불러오지 못했습니다." : null} onRetry={retry} empty={shown.length ? null : "보이는 글과 댓글이 없습니다."}>
          <div className="bulk-actions">
            <label><input type="checkbox" checked={shown.every((item) => selected.includes(item.id))} onChange={(event) => setSelected(event.target.checked ? shown.map((item) => item.id) : [])} />모두 선택 ({selected.length}/{shown.length})</label>
            <input className="bulk-reason" aria-label="숨기거나 삭제하는 사유" placeholder="사유 (작성자에게 보입니다)" maxLength={500} value={reason} onChange={(event) => setReason(event.target.value)} />
            {progress ? <span role="status">{progress}</span> : null}
            <button className="button button-soft" type="button" aria-label="선택한 것 숨기기" disabled={!selected.length || !reason.trim() || Boolean(progress)} onClick={() => void run(false)}>숨기기</button>
            <button className="button button-danger" type="button" aria-label="선택한 것 삭제" disabled={!selected.length || !reason.trim() || Boolean(progress)} onClick={() => void run(true)}>삭제</button>
          </div>
          <ul className="recent-rows" aria-label="새 글과 댓글">
            {shown.map((item) => (
              <li key={item.id}>
                <input type="checkbox" aria-label={`${item.title} 선택`} checked={selected.includes(item.id)} onChange={() => setSelected((current) => current.includes(item.id) ? current.filter((id) => id !== item.id) : [...current, item.id])} />
                <span className="recent-kind">{targetLabel(item.kind)}</span>
                <Link className="recent-title" to={item.path}>{item.title}</Link>
                <span className="recent-author">{item.authorMemberId ? <Link to={`/admin/members/${item.authorMemberId}`}>{item.authorNickname ?? "회원"}</Link> : <>비회원 {item.kind === "PUBLICATION" || item.kind === "COMMENT" ? <GuestBlockButton kind={item.kind} id={item.id} name={item.title} className="row-action" onResult={(next, failed) => { setNotice(next); setError(failed); }} /> : null}</>}</span>
                <time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>
              </li>
            ))}
          </ul>
        </ListState>
        {more}
      </section>
    </AdminPage>
  );
}
