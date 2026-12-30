import { useState } from "react";
import { adminModerationApi, apiFetch, type HiddenPost } from "./api/client";
import AdminPage, { useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

export default function AdminHiddenPostsPage() {
  const { data, error: requestError, loading, retry } = useAbortableRequest<HiddenPost[]>((signal) => apiFetch<HiddenPost[]>("/api/admin/moderation/posts", { signal }), []);
  const [pendingId, setPendingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  useModeratorRedirect(requestError);
  const items = data ?? [];

  async function restore(item: HiddenPost) {
    if (pendingId || !window.confirm(`‘${item.title}’ 글을 다시 공개할까요?`)) return;
    setPendingId(item.id); setError(null); setNotice(null);
    try {
      await adminModerationApi.setPublicationVisibility(item.id, true, "운영자 판단");
      setNotice("글을 다시 공개했습니다.");
      retry();
    } catch {
      setError("글을 다시 공개하지 못했습니다.");
    } finally {
      setPendingId(null);
    }
  }

  return (
    <AdminPage title="숨긴 글" note="운영자가 삭제하거나 숨긴 글입니다. 다시 공개하면 원래 목록에 나타납니다." error={error} notice={notice}>
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="숨긴 글을 불러오는 중..." error={requestError ? "숨긴 글을 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "숨긴 글 없음"}>
          <ul className="entry-list" aria-label="숨긴 글 목록">
            {items.map((item) => (
              <Entry key={item.id} title={item.title}
                meta={<><span>{item.guest ? "비회원 글" : "회원 글"}</span><span>숨긴 시각 <time dateTime={item.hiddenAt}>{formatDateTime(item.hiddenAt)}</time></span><span>사유 {item.reason ?? "회원 콘텐츠 숨김"}</span></>}
                actions={<button className="button button-soft" type="button" disabled={Boolean(pendingId)} onClick={() => void restore(item)}>{pendingId === item.id ? "처리 중..." : "다시 공개"}</button>}>
                {item.excerpt}
              </Entry>
            ))}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
