import { ANIMAL_BOARD_OPTIONS } from "./features/member/AnimalBoardCatalog";
import { useEffect } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { ApiError, apiFetch } from "./api/client";
import BoardPage, { FactList, PostHeader } from "./components/BoardPage";
import ModeratorRemoveButton from "./components/ModeratorRemoveButton";
import PageState from "./components/PageState";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTimeLong } from "./utils/date";
import { setDynamicSeo } from "./utils/seo";

type Adoption = { id: string; title: string; description: string; species: string; breed: string | null; status: string; createdAt: string };
const speciesLabels: Record<string, string> = { ...Object.fromEntries(ANIMAL_BOARD_OPTIONS.map(({ code, label }) => [code, label])), RABBIT: "토끼", FISH: "물고기" };
const STATUS_LABELS: Record<string, string> = { OPEN: "가족을 찾는 중", RESERVED: "상담 중", CLOSED: "상담 종료", ADOPTED: "입양 완료" };

export default function AdoptionDetailPage() {
  const { adoptionId = "" } = useParams();
  const navigate = useNavigate();
  const { data: item, error: requestError, loading, retry } = useAbortableRequest<Adoption>((signal) => apiFetch<Adoption>(`/api/v1/adoptions/${encodeURIComponent(adoptionId)}`, { signal }), [adoptionId]);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "입양 정보를 찾을 수 없습니다." : requestError ? "입양 정보를 불러오지 못했습니다." : null;
  useEffect(() => {
    if (item) setDynamicSeo({ title: item.title, description: item.description, canonicalPath: `/adoptions/${item.id}` });
    else if (error) setDynamicSeo({ title: "페이지를 찾을 수 없습니다", description: error, canonicalPath: `/adoptions/${adoptionId}`, indexable: false });
  }, [adoptionId, error, item]);
  if (error) return <PageState title="입양 글을 열 수 없습니다" message={error}><button className="button button-soft" type="button" onClick={retry}>다시 시도</button><Link className="button button-soft" to="/boards/adoption">입양 목록</Link></PageState>;
  if (!item || loading) return <PageState loading message="입양 정보를 불러오는 중..." />;
  return (
    <BoardPage>
      <article className="post">
        <PostHeader board={{ label: "입양", href: "/boards/adoption" }} title={item.title} meta={<><strong>회원</strong><time dateTime={item.createdAt}>{formatDateTimeLong(item.createdAt)}</time></>} />
        <FactList facts={[
          ["상태", <strong className={item.status === "OPEN" ? "state-label" : "state-label ended"}>{STATUS_LABELS[item.status] ?? item.status}</strong>],
          ["동물", speciesLabels[item.species.toUpperCase()] ?? item.species],
          ["품종", item.breed ?? "정보 없음"],
        ]} />
        <div className="post-body">{item.description}</div>
        <div className="post-tools"><ModeratorRemoveButton kind="ADOPTION" id={item.id} path={`/adoptions/${item.id}`} className="danger" onRemoved={() => navigate("/boards/adoption", { replace: true })} /></div>
      </article>
    </BoardPage>
  );
}
