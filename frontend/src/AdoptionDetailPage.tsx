import { ANIMAL_BOARD_OPTIONS } from "./features/member/AnimalBoardCatalog";
import { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { adoptionApi, ApiError, type AdoptionListing } from "./api/client";
import { useAuth } from "./auth/AuthContext";
import AuthorName from "./components/AuthorName";
import ContactPartnerBox from "./components/ContactPartnerBox";
import BoardPage, { FactList, PostHeader } from "./components/BoardPage";
import ContentComments from "./components/ContentComments";
import PostTools from "./components/PostTools";
import PageState from "./components/PageState";
import { PublicationAttachments } from "./features/publication/components/PublicationAttachments";
import { useExampleMembers } from "./hooks/useExampleMembers";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTimeLong } from "./utils/date";
import { editingError } from "./utils/postingError";
import { setDynamicSeo } from "./utils/seo";

const speciesLabels: Record<string, string> = { ...Object.fromEntries(ANIMAL_BOARD_OPTIONS.map(({ code, label }) => [code, label])), RABBIT: "토끼", FISH: "물고기" };
const STATUS_LABELS: Record<string, string> = { OPEN: "가족을 찾는 중", RESERVED: "상담 중", CLOSED: "상담 종료", ADOPTED: "입양 완료" };

export default function AdoptionDetailPage() {
  const { adoptionId = "" } = useParams();
  const navigate = useNavigate();
  const { data: item, error: requestError, loading, retry } = useAbortableRequest<AdoptionListing>((signal) => adoptionApi.detail(adoptionId, signal), [adoptionId]);
  const { member } = useAuth();
  const examples = useExampleMembers();
  const [saving, setSaving] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "입양 정보를 찾을 수 없습니다." : requestError ? "입양 정보를 불러오지 못했습니다." : null;
  useEffect(() => {
    if (item) setDynamicSeo({ title: item.title, description: item.description, canonicalPath: `/adoptions/${item.id}` });
    else if (error) setDynamicSeo({ title: "페이지를 찾을 수 없습니다", description: error, canonicalPath: `/adoptions/${adoptionId}`, indexable: false });
  }, [adoptionId, error, item]);
  async function changeStatus(status: "OPEN" | "RESERVED" | "ADOPTED") {
    if (!item || saving) return;
    setSaving(true); setActionError(null);
    try { await adoptionApi.changeStatus(item.id, status, item.version); retry(); }
    catch (requestError) { setActionError(editingError(requestError, "상태를 바꾸지 못했습니다.")); }
    finally { setSaving(false); }
  }
  if (error) return <PageState title="입양 글을 열 수 없습니다" message={error}><button className="button button-soft" type="button" onClick={retry}>다시 시도</button><Link className="button button-soft" to="/boards/adoption">입양 목록</Link></PageState>;
  if (!item || loading) return <PageState loading message="입양 정보를 불러오는 중..." />;
  const example = examples.has(item.publisherMemberId);
  const editable = item.status !== "CLOSED";
  const owner = member?.role === "MEMBER" && member.id === item.publisherMemberId;
  return (
    <BoardPage>
      <article className="post">
        <PostHeader board={{ label: "입양", href: "/boards/adoption" }} title={item.title} meta={<><AuthorName id={item.publisherMemberId} nickname={item.authorNickname} /><time dateTime={item.createdAt}>{formatDateTimeLong(item.createdAt)}</time></>} />
        <FactList facts={[
          ["상태", <strong className={item.status === "OPEN" ? "state-label" : "state-label ended"}>{STATUS_LABELS[item.status] ?? item.status}</strong>],
          ["동물", speciesLabels[item.species.toUpperCase()] ?? item.species],
          ["품종", item.breed ?? "정보 없음"],
        ]} />
        <div className="post-body">{item.description}</div>
        <PublicationAttachments kind="ADOPTION" id={item.id} />
        {example ? <p className="post-note" role="note">예시로 올린 글이라 실제 입양 상담을 할 수 없습니다.</p> : null}
        {owner && editable ? (
          <div className="post-actions post-actions-start">
            {item.status !== "OPEN" ? <button className="button button-soft" type="button" disabled={saving} onClick={() => void changeStatus("OPEN")}>다시 가족 찾기</button> : null}
            {item.status === "OPEN" ? <button className="button button-soft" type="button" disabled={saving} onClick={() => void changeStatus("RESERVED")}>상담 중으로</button> : null}
            {item.status !== "ADOPTED" ? <button className="button button-primary" type="button" disabled={saving} onClick={() => void changeStatus("ADOPTED")}>입양 완료</button> : null}
          </div>
        ) : null}
        {actionError ? <p className="form-error" role="alert">{actionError}</p> : null}
        {member?.role === "MEMBER" && !example && (item.status === "OPEN" || item.status === "RESERVED") ? <ContactPartnerBox kind="ADOPTION" id={item.id} owner={owner} /> : null}
        <PostTools kind="ADOPTION" id={item.id} path={`/adoptions/${item.id}`} authorMemberId={item.publisherMemberId} editable={editable} onRemoved={() => navigate("/boards/adoption", { replace: true })} />
      </article>
      <ContentComments kind="ADOPTION" id={item.id} authorId={item.publisherMemberId} path={`/adoptions/${item.id}`} />
    </BoardPage>
  );
}
