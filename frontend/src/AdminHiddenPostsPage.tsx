import { useState } from "react";
import { adminModerationApi } from "./api/admin";
import { ApiError, apiFetch, type ContentKind, type HiddenContent, type HiddenPost } from "./api/client";
import AdminPage, { targetLabel, useModeratorRedirect } from "./components/AdminPage";
import GuestBlockButton from "./components/GuestBlockButton";
import { ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type Hidden = Omit<HiddenPost, "guest"> & { guest?: boolean; label: string; kind: "PUBLICATION" | ContentKind };

const REASON = "운영자 판단";

async function loadHidden(signal: AbortSignal): Promise<Hidden[]> {
  const [posts, contents] = await Promise.all([
    apiFetch<HiddenPost[]>("/api/admin/moderation/posts", { signal }),
    apiFetch<HiddenContent[]>("/api/admin/moderation/content", { signal }),
  ]);
  return [
    ...posts.map((item) => ({ ...item, kind: "PUBLICATION" as const, label: item.guest ? "비회원 글" : "회원 글" })),
    ...contents.map((item) => ({ ...item, label: targetLabel(item.kind) })),
  ].sort((a, b) => Date.parse(b.hiddenAt) - Date.parse(a.hiddenAt));
}

function change(item: Hidden, erase: boolean): Promise<unknown> {
  if (erase) return adminModerationApi.erase(item.kind, item.id, item.reason ?? REASON);
  return item.kind === "PUBLICATION" ? adminModerationApi.setPublicationVisibility(item.id, true, REASON) : adminModerationApi.setContentVisibility(item.kind, item.id, true, REASON);
}

export default function AdminHiddenPostsPage() {
  const { data, error: requestError, loading, retry } = useAbortableRequest<Hidden[]>(loadHidden, []);
  const [gone, setGone] = useState<string[]>([]);
  const [selected, setSelected] = useState<string[]>([]);
  const [openId, setOpenId] = useState<string | null>(null);
  const [progress, setProgress] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  useModeratorRedirect(requestError);
  const items = (data ?? []).filter((item) => !gone.includes(item.id));
  const chosen = items.filter((item) => selected.includes(item.id));

  async function run(targets: Hidden[], erase: boolean) {
    const what = targets.length === 1 ? `‘${targets[0].title}’ 글을` : `선택한 글 ${targets.length}개를`;
    if (!targets.length || progress || !window.confirm(erase ? `${what} 영구 삭제할까요? 사진과 댓글까지 지워지고 되돌릴 수 없습니다.` : `${what} 다시 공개할까요?`)) return;
    setError(null); setNotice(null);
    const done: string[] = [];
    let reported = 0;
    // One after another: each one is recorded, and one that fails does not stop the others.
    for (const [index, item] of targets.entries()) {
      setProgress(`${index + 1}/${targets.length} 처리 중...`);
      try { await change(item, erase); done.push(item.id); } catch (failure) {
        if (failure instanceof ApiError && failure.problem.code === "OPEN_REPORT") reported += 1;
      }
    }
    setGone((current) => [...current, ...done]);
    setSelected((current) => current.filter((id) => !done.includes(id)));
    if (done.length) setNotice(erase ? `글 ${done.length}개를 영구 삭제했습니다.` : `글 ${done.length}개를 다시 공개했습니다.`);
    const failed = targets.length - done.length - reported;
    setError([
      reported ? `${reported}개는 처리하지 않은 신고가 있어 삭제하지 않았습니다. 신고 처리에서 먼저 처리해 주세요.` : "",
      failed ? `${failed}개를 ${erase ? "삭제하지" : "다시 공개하지"} 못했습니다. 이미 지워졌을 수 있으니 새로고침해서 확인해 주세요.` : "",
    ].filter(Boolean).join(" ") || null);
    setProgress(null);
  }

  return (
    <AdminPage title="숨긴 글" note="다시 공개하면 원래 목록에 나타납니다. 삭제하면 사진과 댓글까지 지워지고 되돌릴 수 없습니다." error={error} notice={notice}>
      <section aria-busy={loading}>
        <ListState loading={loading} loadingText="숨긴 글을 불러오는 중..." error={requestError ? "숨긴 글을 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "숨긴 글 없음"}>
          <div className="bulk-actions">
            <label><input type="checkbox" checked={chosen.length === items.length} onChange={(event) => setSelected(event.target.checked ? items.map((item) => item.id) : [])} />모두 선택 ({chosen.length}/{items.length})</label>
            {progress ? <span role="status">{progress}</span> : null}
            <button className="button button-soft" type="button" aria-label="선택한 글 다시 공개" disabled={!chosen.length || Boolean(progress)} onClick={() => void run(chosen, false)}>다시 공개</button>
            <button className="button button-danger" type="button" aria-label="선택한 글 삭제" disabled={!chosen.length || Boolean(progress)} onClick={() => void run(chosen, true)}>삭제</button>
          </div>
          <ul className="entry-list compact-rows side-actions" aria-label="숨긴 글 목록">
            {items.map((item) => (
              <li key={item.id}>
                <div className="entry-head"><input type="checkbox" aria-label={`${item.title} 선택`} checked={selected.includes(item.id)} onChange={() => setSelected((current) => current.includes(item.id) ? current.filter((id) => id !== item.id) : [...current, item.id])} /><h2>{item.title}</h2></div>
                <p className="entry-meta">
                  <span>{item.label}</span><time dateTime={item.hiddenAt}>{formatDateTime(item.hiddenAt)}</time><span>{item.reason ?? "회원 콘텐츠 숨김"}</span>
                  <button className="row-action" type="button" aria-expanded={openId === item.id} onClick={() => setOpenId(openId === item.id ? null : item.id)}>{openId === item.id ? "내용 접기" : "내용 보기"}</button>
                  {item.guest ? <GuestBlockButton kind="PUBLICATION" id={item.id} className="row-action" onResult={(next, failed) => { setNotice(next); setError(failed); }} /> : null}
                </p>
                {openId === item.id ? <p className="entry-body">{item.excerpt}</p> : null}
                <div className="entry-actions">
                  <button className="button button-soft" type="button" disabled={Boolean(progress)} onClick={() => void run([item], false)}>다시 공개</button>
                  <button className="button button-danger" type="button" disabled={Boolean(progress)} onClick={() => void run([item], true)}>삭제</button>
                </div>
              </li>
            ))}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
