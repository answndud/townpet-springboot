import { apiFetch } from "./api/client";
import AdminPage, { ReviewState, useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type Correction = { id: string; memberId: string; title: string; body: string; status: string; createdAt: string };

export default function AdminCorrectionPage() {
  const { data, error, loading, retry } = useAbortableRequest<Correction[]>((signal) => apiFetch<Correction[]>("/api/admin/corrections", { signal }), []);
  useModeratorRedirect(error);
  const items = data ?? [];
  return (
    <AdminPage title="정정 요청">
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="정정 요청을 불러오는 중..." error={error ? "정정 요청을 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "정정 요청 없음"}>
          <ul className="entry-list" aria-label="정정 요청 목록">
            {items.map((item) => <Entry key={item.id} title={item.title} state={<ReviewState status={item.status} />} meta={<><time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time><span className="entry-id">{item.memberId}</span></>}>{item.body}</Entry>)}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
