import { Link, useParams } from "react-router-dom";
import { ApiError, catalogApi, type Neighborhood } from "./api/client";
import BoardPage, { BoardHeading, DataRows } from "./components/BoardPage";
import PageState from "./components/PageState";
import { useAbortableRequest } from "./hooks/useAbortableRequest";

/** The boards that can be narrowed to one neighborhood. */
const BOARDS = [
  { href: "/marketplace", title: "동네 거래", note: "용품 판매·대여·나눔" },
  { href: "/lost-found", title: "찾습니다", note: "10km 안에서 잃어버리거나 보호 중인 동물" },
  { href: "/gatherings", title: "모임", note: "산책과 만남" },
  { href: "/care", title: "돌봄", note: "돌봄을 부탁하는 글" },
];

export default function TownLandingPage() {
  const { townSlug = "" } = useParams();
  const { data: town, error: requestError } = useAbortableRequest<Neighborhood>((signal) => catalogApi.neighborhood(townSlug, signal), [townSlug]);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "지역을 찾을 수 없습니다." : requestError ? "지역 정보를 불러오지 못했습니다." : null;
  if (error) return <PageState message={error}><Link className="button button-soft" to="/">홈으로</Link></PageState>;
  if (!town) return <PageState loading message="지역 정보를 불러오는 중..." />;
  return (
    <BoardPage>
      <BoardHeading title={town.name} note="게시판을 누르면 이 동네 글만 나옵니다." />
      <section className="ruled-list">
        <DataRows label={`${town.name} 게시판`} title="게시판" columns={[{ label: "내용", width: "minmax(0,1fr)" }]}
          rows={BOARDS.map((board) => ({ key: board.href, href: `${board.href}?town=${town.id}`, title: board.title, cells: [board.note] }))} />
      </section>
    </BoardPage>
  );
}
