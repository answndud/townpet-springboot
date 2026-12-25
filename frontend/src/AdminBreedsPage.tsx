import { Link } from "react-router-dom";
import { apiFetch, type Breed } from "./api/client";
import AdminPage, { useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";

const SPECIES: Record<string, string> = { DOG: "강아지", CAT: "고양이" };

export default function AdminBreedsPage() {
  const { data, error, loading, retry } = useAbortableRequest<Breed[]>((signal) => apiFetch<Breed[]>("/api/admin/breeds", { signal }), []);
  useModeratorRedirect(error);
  const items = data ?? [];
  return (
    <AdminPage title="품종 카탈로그">
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="품종을 불러오는 중..." error={error ? "품종 카탈로그를 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "품종 없음"}>
          <ul className="entry-list" aria-label="품종 목록">
            {items.map((item) => <Entry key={item.code} title={<Link to={`/lounges/breeds/${item.code}`}>{item.name}</Link>} state={<span className="state-label ended">{SPECIES[item.species] ?? item.species}</span>}>{item.description}</Entry>)}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
