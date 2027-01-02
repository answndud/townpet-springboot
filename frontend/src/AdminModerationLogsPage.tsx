import { Link } from "react-router-dom";
import { apiFetch } from "./api/client";
import AdminPage, { actionLabel, targetLabel, useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { useLoadMore } from "./hooks/useLoadMore";
import { formatDateTime } from "./utils/date";

type Log = { id: string; actorNickname: string; targetMemberId: string | null; targetNickname: string | null; targetType: string; targetTitle: string | null; action: string; reason: string | null; createdAt: string };

export default function AdminModerationLogsPage() {
  const { items, error, loading, retry, more } = useLoadMore<Log>((cursor, signal) => apiFetch(`/api/admin/moderation-logs${cursor ? `?cursor=${encodeURIComponent(cursor)}` : ""}`, { signal }), []);
  useModeratorRedirect(error);
  return (
    <AdminPage title="운영 로그">
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="운영 로그를 불러오는 중..." error={error ? "운영 로그를 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "아직 기록이 없습니다."}>
          <ul className="entry-list compact-rows log-rows" aria-label="운영 로그 목록">
            {items.map((item) => (
              <Entry key={item.id} title={`${targetLabel(item.targetType)} ${actionLabel(item.action)}`}
                meta={<><time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>{item.targetTitle ? <span className="log-title">{item.targetTitle}</span> : null}{item.targetMemberId ? <Link to={`/admin/members/${item.targetMemberId}`}>{item.targetNickname ?? "회원"}</Link> : null}<span>운영자 {item.actorNickname}</span></>}>
                {["POSTING_SWITCH", "BANNED_WORD"].includes(item.targetType) || item.action === "SEARCHED" ? null : item.reason ?? "사유 없음"}
              </Entry>
            ))}
          </ul>
        </ListState>
        {more}
      </section>
    </AdminPage>
  );
}
