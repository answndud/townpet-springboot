import { Link, useParams } from "react-router-dom";
import { ApiError, catalogApi, type Neighborhood } from "./api/client";
import BoardPage, { BoardHeading, DataRows } from "./components/BoardPage";
import PageState from "./components/PageState";
import { useAbortableRequest } from "./hooks/useAbortableRequest";

export const TOWN_SECTIONS: Record<string, { title: string; href: string; note: string }> = {
  community: { title: "동네 게시판", href: "/", note: "이웃이 쓴 최신 글" },
  adoption: { title: "입양 정보", href: "/boards/adoption", note: "가족을 찾는 동물" },
  marketplace: { title: "동네 거래", href: "/marketplace", note: "용품 판매·대여·나눔" },
  guides: { title: "지역 가이드", href: "/guides", note: "병원·산책·복지 안내" },
};

export default function TownLandingPage() {
  const { townSlug = "" } = useParams();
  const { data: town, error: requestError } = useAbortableRequest<Neighborhood>((signal) => catalogApi.neighborhood(townSlug, signal), [townSlug]);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "지역을 찾을 수 없습니다." : requestError ? "지역 정보를 불러오지 못했습니다." : null;
  if (error) return <PageState message={error}><Link className="button button-soft" to="/">홈으로</Link></PageState>;
  if (!town) return <PageState loading message="지역 정보를 불러오는 중..." />;
  return (
    <BoardPage>
      <BoardHeading title={town.name} note="이 동네에서 볼 수 있는 게시판입니다." />
      <section className="ruled-list">
        <DataRows label={`${town.name} 게시판`} title="게시판" columns={[{ label: "내용", width: "minmax(0,1fr)" }]}
          rows={Object.entries(TOWN_SECTIONS).map(([slug, section]) => ({ key: slug, href: section.href, title: section.title, cells: [section.note] }))} />
      </section>
    </BoardPage>
  );
}
