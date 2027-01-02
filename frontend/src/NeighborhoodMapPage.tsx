import { Link, useSearchParams } from "react-router-dom";
import { catalogApi, type Neighborhood } from "./api/client";
import BoardPage, { BoardHeading, DataRows, ListState } from "./components/BoardPage";
import BoardSearch from "./components/BoardSearch";
import { regionOf, regionsOf } from "./features/neighborhood/regions";
import { useAbortableRequest } from "./hooks/useAbortableRequest";

export default function NeighborhoodMapPage() {
  const [params, setParams] = useSearchParams();
  const { data, error, loading, retry } = useAbortableRequest<Neighborhood[]>((signal) => catalogApi.neighborhoods(signal), []);
  const items = data ?? [];
  const region = params.get("region") ?? "";
  const query = params.get("q") ?? "";
  const words = query.split(/\s+/).filter(Boolean);
  const shown = query ? items.filter((item) => words.every((word) => item.name.includes(word))) : items.filter((item) => regionOf(item) === region);
  const choosing = !query && !region;
  const rows = choosing
    ? regionsOf(items).map((name) => ({ key: name, href: `?region=${encodeURIComponent(name)}`, title: name, cells: [`${items.filter((item) => regionOf(item) === name).length}곳`] }))
    : shown.map((item) => ({ key: item.id, href: `/towns/${item.slug}`, title: item.name }));
  return (
    <BoardPage>
      <BoardHeading title={region && !query ? `동네: ${region}` : "동네"} note="동네를 고르면 그곳에서 볼 수 있는 게시판이 나옵니다.">
        {choosing ? null : <Link className="button button-soft" to="/campaigns/neighborhood-map">전체 지역</Link>}
      </BoardHeading>
      <section className="ruled-list">
        <ListState loading={loading} loadingText="지역을 불러오는 중..." error={error ? "지역 목록을 불러오지 못했습니다." : null} onRetry={retry}
          empty={rows.length ? null : query ? `"${query}"에 맞는 동네가 없습니다. 시·군·구 이름으로 찾아 주세요.` : "등록된 지역이 없습니다."}>
          <DataRows short={choosing} label="지역 목록" title="지역" columns={choosing ? [{ label: "시·군·구", width: "80px", number: true }] : []} rows={rows} />
        </ListState>
        <BoardSearch label="동네 검색" inputLabel="시·군·구 이름" query={query} onSearch={(next) => setParams(next ? { q: next } : {})} />
      </section>
      <p className="toolbar-note">지역 자료: 행정안전부 주민등록 인구통계 (2026년 11월)</p>
    </BoardPage>
  );
}
