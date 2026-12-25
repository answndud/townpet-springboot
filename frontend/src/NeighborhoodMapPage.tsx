import { catalogApi, type Neighborhood } from "./api/client";
import BoardPage, { BoardHeading, DataRows, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";

export default function NeighborhoodMapPage() {
  const { data: loadedItems, error: requestError, loading } = useAbortableRequest<Neighborhood[]>((signal) => catalogApi.neighborhoods(signal), []);
  const items = loadedItems ?? [];
  const error = requestError ? "지역 목록을 불러오지 못했습니다." : null;
  return (
    <BoardPage>
      <BoardHeading title="지역" note="동네를 고르면 그 지역의 게시판을 볼 수 있습니다." />
      <section className="ruled-list">
        <ListState loading={loading} loadingText="지역을 불러오는 중..." error={error} empty={items.length ? null : "등록된 지역이 없습니다."}>
          <DataRows label="지역 목록" title="지역" rows={items.map((item) => ({ key: item.id, href: `/towns/${item.slug}`, title: item.name }))} />
        </ListState>
      </section>
    </BoardPage>
  );
}
