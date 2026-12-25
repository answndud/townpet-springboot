import { Link, useParams } from "react-router-dom";
import { ApiError, catalogApi, type Neighborhood } from "./api/client";
import BoardPage, { BoardHeading } from "./components/BoardPage";
import PageState from "./components/PageState";
import { TOWN_SECTIONS } from "./TownLandingPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";

export default function TownSectionPage() {
  const { townSlug = "", sectionSlug = "" } = useParams();
  const { data: town, error: requestError } = useAbortableRequest<Neighborhood>((signal) => catalogApi.neighborhood(townSlug, signal), [townSlug]);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "지역을 찾을 수 없습니다." : requestError ? "지역 정보를 불러오지 못했습니다." : null;
  const section = TOWN_SECTIONS[sectionSlug];
  if (!section) return <PageState title="페이지를 찾을 수 없습니다" message="없는 지역 메뉴입니다."><Link className="button button-soft" to={`/towns/${townSlug}`}>지역 홈</Link></PageState>;
  if (error) return <PageState message={error}><Link className="button button-soft" to="/">홈으로</Link></PageState>;
  if (!town) return <PageState loading message="지역 정보를 불러오는 중..." />;
  return (
    <BoardPage>
      <BoardHeading title={`${town.name} ${section.title}`} note={section.note} />
      <div className="post-actions post-actions-start">
        <Link className="button button-primary" to={section.href}>{section.title} 보기</Link>
        <Link className="button button-soft" to={`/towns/${town.slug}`}>지역 홈</Link>
      </div>
    </BoardPage>
  );
}
