import { apiFetch } from "./api/client";
import AdminPage, { useModeratorRedirect } from "./components/AdminPage";
import { DataRows, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type Candidate = { publicationId: string; title: string; createdAt: string };
type Ranking = { strategy: string; candidates: Candidate[] };
const strategyLabels: Record<string, string> = { PUBLIC_VIEW_COUNT_RECENCY: "조회 수와 최신 순" };

export default function AdminPersonalizationPage() {
  const { data: ranking, error, loading, retry } = useAbortableRequest<Ranking>((signal) => apiFetch<Ranking>("/api/admin/personalization", { signal }), []);
  useModeratorRedirect(error);
  const candidates = ranking?.candidates ?? [];
  return (
    <AdminPage title="피드 개인화 근거" note={ranking ? `고르는 기준: ${strategyLabels[ranking.strategy] ?? ranking.strategy}` : undefined}>
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="개인화 정보를 불러오는 중..." error={error ? "개인화 정보를 불러오지 못했습니다." : null} onRetry={retry} empty={candidates.length ? null : "후보 없음"}>
          <DataRows label="개인화 후보" columns={[{ label: "작성", width: "170px" }]}
            rows={candidates.map((item) => ({ key: item.publicationId, href: `/posts/${item.publicationId}`, title: item.title, cells: [<time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>] }))} />
        </ListState>
      </section>
    </AdminPage>
  );
}
