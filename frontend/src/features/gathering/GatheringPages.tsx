import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { ApiError, gatheringApi, type Gathering } from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import AuthorName from "../../components/AuthorName";
import BoardPage, { BoardHeading, DataRows, FactList, ListState, PostHeader } from "../../components/BoardPage";
import { BoardForm, MemberFormPage } from "../../components/FormPage";
import { SectionHeading } from "../../components/PostRows";
import ContentComments from "../../components/ContentComments";
import PostTools from "../../components/PostTools";
import PageState from "../../components/PageState";
import { MyNeighborhoodToolbar, useMyNeighborhoodFilter } from "../neighborhood/MyNeighborhoodFilter";
import NeighborhoodField, { usePostNeighborhood } from "../neighborhood/NeighborhoodField";
import WriteLink from "../../components/WriteLink";
import { useExampleMembers } from "../../hooks/useExampleMembers";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { useLoadMore } from "../../hooks/useLoadMore";
import { formatDateCompactTime, formatDateTimeLong, toDateTimeLocalValue } from "../../utils/date";
import { setDynamicSeo } from "../../utils/seo";
import { EXAMPLE_NOTICE, editingError, isExamplePost, postingError } from "../../utils/postingError";
import { draftName, useDraft } from "../../hooks/useDraft";

function gatheringState(item: Gathering) {
  if (item.status === "CANCELLED") return { label: "취소", open: false };
  if (new Date(item.startsAt).getTime() <= Date.now()) return { label: "지난 모임", open: false };
  return item.participantCount >= item.capacity ? { label: "마감", open: false } : { label: "모집 중", open: true };
}

function GatheringState({ item }: { item: Gathering }) {
  const { label, open } = gatheringState(item);
  return <strong className={open ? "state-label" : "state-label ended"}>{label}</strong>;
}

export function GatheringListPage() {
  const near = useMyNeighborhoodFilter();
  const { items: gatherings, error: requestError, loading, retry, more } = useLoadMore<Gathering>((cursor, signal) => gatheringApi.list({ cursor, neighborhoodId: near.neighborhoodId }, signal), [near.neighborhoodId]);
  return (
    <BoardPage>
      <BoardHeading title="동네 모임" note="산책이나 정보 나눔처럼 직접 만나는 모임입니다.">
        <WriteLink to="/gatherings/new">모임 만들기</WriteLink>
      </BoardHeading>
      <section className={near.available ? undefined : "ruled-list"} aria-busy={loading}>
        <MyNeighborhoodToolbar filter={near} />
        <ListState loading={loading} loadingText="모임을 불러오는 중..." error={requestError ? "모임을 불러오지 못했습니다." : null} onRetry={retry} empty={gatherings.length ? null : near.on ? `${near.label}로 올린 모임이 없습니다.` : "예정된 모임이 없습니다."}>
          <DataRows label="모임 목록" lead={{ label: "상태", width: "72px" }} columns={[{ label: "일시", width: "148px" }, { label: "장소", width: "132px" }, { label: "인원", width: "52px", number: true }]}
            rows={gatherings.map((item) => ({ key: item.id, href: `/gatherings/${item.id}`, lead: <GatheringState item={item} />, title: item.title, cells: [<time dateTime={item.startsAt}>{formatDateCompactTime(item.startsAt)}</time>, item.location, `${item.participantCount}/${item.capacity}`] }))} />
        </ListState>
        {more}
      </section>
    </BoardPage>
  );
}

export function GatheringDetailPage() {
  const { gatheringId = "" } = useParams();
  const navigate = useNavigate();
  const { member } = useAuth();
  const examples = useExampleMembers();
  const { data: item, error: requestError, loading, retry } = useAbortableRequest<Gathering>((signal) => gatheringApi.detail(gatheringId, signal), [gatheringId]);
  const [actionError, setActionError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "모임을 찾을 수 없습니다." : requestError ? "모임을 불러오지 못했습니다." : null;
  useEffect(() => {
    if (item) setDynamicSeo({ title: item.title, description: item.description, canonicalPath: `/gatherings/${item.id}` });
    else if (requestError) setDynamicSeo({ title: "페이지를 찾을 수 없습니다", description: error ?? "모임을 불러오지 못했습니다.", canonicalPath: `/gatherings/${gatheringId}`, indexable: false });
  }, [error, gatheringId, item, requestError]);
  async function change(action: "join" | "leave" | "cancel") { if (saving) return; setSaving(true); setActionError(null); try { await gatheringApi[action](gatheringId); retry(); } catch (requestError) { if (requestError instanceof ApiError && requestError.status === 401) navigate(`/login?next=/gatherings/${gatheringId}`); else if (requestError instanceof ApiError && requestError.problem.code === "REMOVED_FROM_GATHERING") setActionError("모임을 연 사람이 참여를 취소해 다시 참여할 수 없습니다."); else if (requestError instanceof ApiError && requestError.status === 409 && !isExamplePost(requestError)) setActionError("모임 정원이 가득 찼습니다."); else setActionError(postingError(requestError, requestError instanceof ApiError ? requestError.message : "요청을 처리하지 못했습니다.")); } finally { setSaving(false); } }
  if (error && !item) return <PageState message={error}><Link className="button button-soft" to="/gatherings">모임 목록</Link></PageState>;
  if (!item || loading) return <PageState loading message="모임을 불러오는 중..." />;
  const upcoming = item.status === "ACTIVE" && new Date(item.startsAt).getTime() > Date.now();
  const example = examples.has(item.hostMemberId);
  const host = member?.role === "MEMBER" && member.id === item.hostMemberId;
  return (
    <BoardPage>
      <article className="post">
        <PostHeader board={{ label: "모임", href: "/gatherings" }} title={item.title} meta={<><AuthorName id={item.hostMemberId} nickname={item.authorNickname} /><span>{item.participantCount}/{item.capacity}명 참여</span></>} />
        <FactList facts={[["상태", <GatheringState item={item} />], ["일시", <time dateTime={item.startsAt}>{formatDateTimeLong(item.startsAt)}</time>], ["장소", item.location], ...(item.neighborhoodName ? [["동네", item.neighborhoodName] as const] : [])]} />
        <div className="post-body">{item.description}</div>
        {actionError ? <p className="form-error" role="alert">{actionError}</p> : null}
        {example ? <p className="post-note" role="note">{EXAMPLE_NOTICE}</p> : null}
        {upcoming ? (
          <div className="post-actions post-actions-start">
            {!member && !example ? <Link className="button button-primary" to={`/login?next=/gatherings/${item.id}`}>로그인하고 참여하기</Link> : null}
            {member?.role === "MEMBER" && !host && !example && !item.joined ? <button className="button button-primary" type="button" disabled={saving} onClick={() => void change("join")}>참여하기</button> : null}
            {member?.role === "MEMBER" && item.joined ? <button className="button button-soft" type="button" disabled={saving} onClick={() => void change("leave")}>참여 취소</button> : null}
            {host ? <button className="button button-danger" type="button" disabled={saving} onClick={() => { if (window.confirm("모임을 취소할까요? 참여한 사람에게 알림이 가고, 되돌릴 수 없습니다.")) void change("cancel"); }}>모임 취소</button> : null}
          </div>
        ) : null}
        <PostTools kind="GATHERING" id={item.id} path={`/gatherings/${item.id}`} authorMemberId={item.hostMemberId} editable={upcoming} onRemoved={() => navigate("/gatherings", { replace: true })} />
      </article>
      {host ? <Participants gatheringId={item.id} count={item.participantCount} removable={upcoming} onRemoved={retry} /> : null}
      <ContentComments kind="GATHERING" id={item.id} path={`/gatherings/${item.id}`} />
    </BoardPage>
  );
}

function Participants({ gatheringId, count, removable, onRemoved }: { gatheringId: string; count: number; removable: boolean; onRemoved: () => void }) {
  const { data, error, loading, retry } = useAbortableRequest((signal) => gatheringApi.participants(gatheringId, signal), [gatheringId, count]);
  const [removing, setRemoving] = useState(false);
  const [failed, setFailed] = useState(false);
  async function remove(memberId: string, nickname: string) {
    if (removing || !window.confirm(`${nickname}님을 모임에서 내보낼까요? 알림이 가고 다시 참여할 수 없습니다.`)) return;
    setRemoving(true); setFailed(false);
    try { await gatheringApi.remove(gatheringId, memberId); onRemoved(); }
    catch { setFailed(true); }
    finally { setRemoving(false); }
  }
  return (
    <section aria-busy={loading}>
      <SectionHeading title={`참여자 ${count}명`} />
      {failed ? <p className="form-error" role="alert">참여자를 내보내지 못했습니다. 새로고침한 뒤 다시 시도해 주세요.</p> : null}
      <ListState loading={loading} loadingText="참여자를 불러오는 중..." error={error ? "참여자를 불러오지 못했습니다." : null} onRetry={retry} empty={data?.length ? null : "아직 참여한 사람이 없습니다."}>
        <ul className="entry-list" aria-label="참여자 목록">{data?.map((person) => <li key={person.memberId}><p className="comment-meta"><Link to={`/members/${person.memberId}`}>{person.nickname}</Link>{removable ? <button className="comment-action comment-action-danger" type="button" disabled={removing} aria-label={`${person.nickname} 내보내기`} onClick={() => void remove(person.memberId, person.nickname)}>내보내기</button> : null}</p></li>)}</ul>
      </ListState>
    </section>
  );
}

export function GatheringEditPage() {
  const { gatheringId = "" } = useParams();
  const { data: item, error } = useAbortableRequest<Gathering>((signal) => gatheringApi.detail(gatheringId, signal), [gatheringId]);
  if (error) return <PageState message="수정할 모임을 불러오지 못했습니다."><Link className="button button-soft" to={`/gatherings/${gatheringId}`}>모임으로</Link></PageState>;
  return item ? <GatheringFormPage item={item} /> : <PageState loading message="수정할 모임을 불러오는 중..." />;
}

export function GatheringFormPage({ item }: { item?: Gathering }) {
  const navigate = useNavigate();
  const [form, setForm, clearDraft] = useDraft(draftName("gathering", item), item ? { title: item.title, description: item.description, location: item.location, startsAt: toDateTimeLocalValue(new Date(item.startsAt)), capacity: String(item.capacity) } : { title: "", description: "", location: "", startsAt: "", capacity: "8" });
  const [neighborhoodId, setNeighborhoodId] = usePostNeighborhood(item ? item.neighborhoodId ?? null : undefined);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  async function submit(event: FormEvent) { event.preventDefault(); if (saving) return; setSaving(true); setError(null); try { const input = { ...form, neighborhoodId: neighborhoodId || null, startsAt: new Date(form.startsAt).toISOString(), capacity: Number(form.capacity) }; const saved = item ? await gatheringApi.update(item.id, { ...input, version: item.version }) : await gatheringApi.create(input); clearDraft(); navigate(`/gatherings/${saved.id}`, { replace: true }); } catch (requestError) { if (requestError instanceof ApiError && requestError.status === 401) navigate(`/login?next=${item ? `/gatherings/${item.id}/edit` : "/gatherings/new"}`); else if (item) setError(editingError(requestError, "모임을 고치지 못했습니다. 일시가 지금 이후인지 확인해 주세요.")); else setError(postingError(requestError, "모임을 만들지 못했습니다. 일시와 정원을 확인해 주세요.")); } finally { setSaving(false); } }
  return (
    <MemberFormPage title={item ? "모임 수정" : "모임 만들기"} note="장소는 누구나 볼 수 있습니다. 집 주소 대신 공원이나 가게 이름을 적어 주세요.">
      <BoardForm onSubmit={submit} error={error} cancelHref={item ? `/gatherings/${item.id}` : "/gatherings"} onCancel={item ? clearDraft : undefined} submitLabel={item ? "수정 저장" : "모임 만들기"} pendingLabel={item ? "저장 중..." : "만드는 중..."} pending={saving}>
        <label>제목<input required maxLength={160} value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} /></label>
        <div className="field-pair">
          <label>일시<input required min={toDateTimeLocalValue(new Date())} type="datetime-local" value={form.startsAt} onChange={(event) => setForm({ ...form, startsAt: event.target.value })} /></label>
          <label>정원<input required min="2" max="100" type="number" inputMode="numeric" value={form.capacity} onChange={(event) => setForm({ ...form, capacity: event.target.value })} /></label>
        </div>
        <NeighborhoodField value={neighborhoodId} onChange={setNeighborhoodId} />
        <label>장소<input required maxLength={200} value={form.location} onChange={(event) => setForm({ ...form, location: event.target.value })} /></label>
        <label>설명<textarea required rows={8} maxLength={5000} value={form.description} onChange={(event) => setForm({ ...form, description: event.target.value })} /></label>
      </BoardForm>
    </MemberFormPage>
  );
}
