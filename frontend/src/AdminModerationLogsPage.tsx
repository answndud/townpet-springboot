import { apiFetch } from "./api/client";
import AdminPage, { actionLabel, targetLabel, useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type Log = { id: string; actorMemberId: string; targetMemberId: string | null; targetType: string; targetId: string | null; action: string; reason: string | null; createdAt: string };

export default function AdminModerationLogsPage() {
  const { data, error, loading, retry } = useAbortableRequest<Log[]>((signal) => apiFetch<Log[]>("/api/admin/moderation-logs", { signal }), []);
  useModeratorRedirect(error);
  const items = data ?? [];
  return (
    <AdminPage title="운영 로그">
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="운영 로그를 불러오는 중..." error={error ? "운영 로그를 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "로그 없음"}>
          <ul className="entry-list" aria-label="운영 로그 목록">
            {items.map((item) => (
              <Entry key={item.id} title={`${targetLabel(item.targetType)} ${actionLabel(item.action)}`}
                meta={<><time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time><span className="entry-id">대상 {item.targetId ?? item.targetMemberId ?? "없음"}</span><span className="entry-id">운영자 {item.actorMemberId}</span></>}>
                {item.reason ?? "사유 없음"}
              </Entry>
            ))}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
