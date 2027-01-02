import { CountField, DateInput, TextArea } from "../../components/Fields";
import { FormEvent, useEffect, useState } from "react";
import { Link, Navigate, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { ApiError, volunteerApi, type VolunteerOpportunity } from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import AuthorName from "../../components/AuthorName";
import BoardPage, { BoardHeading, DataRows, FactList, ListState, PostHeader } from "../../components/BoardPage";
import ContentComments from "../../components/ContentComments";
import { BoardForm, MemberFormPage } from "../../components/FormPage";
import PageState from "../../components/PageState";
import PostTools from "../../components/PostTools";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { useLoadMore } from "../../hooks/useLoadMore";
import { draftName, useDraft } from "../../hooks/useDraft";
import { useExampleMembers } from "../../hooks/useExampleMembers";
import { formatDateCompactTime, formatDateTimeLong, toDateTimeLocalValue } from "../../utils/date";
import { EXAMPLE_NOTICE, editingError, postingError } from "../../utils/postingError";
import { setDynamicSeo } from "../../utils/seo";
import ContactMemoBox from "../../components/ContactMemoBox";
import OwnApplication from "../../components/OwnApplication";
import WriteLink from "../../components/WriteLink";
import VolunteerApplications from "./VolunteerApplications";

function volunteerState(item: VolunteerOpportunity) {
  if (item.status === "CLOSED") return { label: "취소", open: false };
  if (new Date(item.startsAt).getTime() <= Date.now()) return { label: "지난 봉사", open: false };
  return item.status === "FULL" ? { label: "마감", open: false } : { label: "모집 중", open: true };
}

function VolunteerState({ item }: { item: VolunteerOpportunity }) {
  const { label, open } = volunteerState(item);
  return <strong className={open ? "state-label" : "state-label ended"}>{label}</strong>;
}

export function VolunteerListPage() {
  const [search] = useSearchParams();
  const { items: opportunities, error, loading, retry, more } = useLoadMore<VolunteerOpportunity>((cursor, signal) => volunteerApi.list({ cursor }, signal), []);
  // Notifications sent before each post had a page of its own.
  const commented = search.get("comments");
  if (commented) return <Navigate to={`/volunteer/${encodeURIComponent(commented)}`} replace />;
  return (
    <BoardPage>
      <BoardHeading title="봉사 기회" note="보호소와 단체에서 함께할 사람을 찾습니다.">
        <WriteLink to="/volunteer/new">글쓰기</WriteLink>
      </BoardHeading>
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="봉사 기회를 불러오는 중..." error={error ? "봉사 기회를 불러오지 못했습니다." : null} onRetry={retry} empty={opportunities.length ? null : "예정된 봉사 기회가 없습니다."}>
          <DataRows label="봉사 기회 목록" lead={{ label: "상태", width: "72px" }} columns={[{ label: "일시", width: "148px" }, { label: "장소", width: "132px" }, { label: "정원", width: "52px", number: true }]}
            rows={opportunities.map((item) => ({ key: item.id, href: `/volunteer/${item.id}`, lead: <VolunteerState item={item} />, title: item.title, cells: [<time dateTime={item.startsAt}>{formatDateCompactTime(item.startsAt)}</time>, item.location, `${item.capacity}명`] }))} />
        </ListState>
        {more}
      </section>
    </BoardPage>
  );
}

export function VolunteerDetailPage() {
  const { opportunityId = "" } = useParams();
  const navigate = useNavigate();
  const { member, status } = useAuth();
  const examples = useExampleMembers();
  const path = `/volunteer/${opportunityId}`;
  const { data: item, error: requestError, loading, retry } = useAbortableRequest<VolunteerOpportunity>((signal) => volunteerApi.detail(opportunityId, signal), [opportunityId]);
  // Undefined until it is known, so that the button to apply does not appear first.
  const { data: own } = useAbortableRequest(
    async (signal) => item && member?.role === "MEMBER" && member.id !== item.publisherMemberId
      ? { application: await volunteerApi.ownApplication(item.id, signal).catch(() => undefined) }
      : null,
    [item, member?.id, member?.role],
  );
  const applied = own?.application && own.application.status !== "WITHDRAWN" ? own.application : null;
  const [message, setMessage] = useState<string | null>(null);
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "봉사 기회를 찾을 수 없습니다." : requestError ? "봉사 기회를 불러오지 못했습니다." : null;
  useEffect(() => {
    if (item) setDynamicSeo({ title: item.title, description: item.description, canonicalPath: path });
    else if (error) setDynamicSeo({ title: "페이지를 찾을 수 없습니다", description: error, canonicalPath: path, indexable: false });
  }, [error, item, path]);

  async function run(action: () => Promise<unknown>, done: string, failed: (error: unknown) => string) {
    if (pending) return;
    setPending(true); setActionError(null); setNotice(null);
    try { await action(); setMessage(null); setNotice(done); retry(); }
    catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) navigate(`/login?next=${path}`);
      else setActionError(failed(requestError));
    } finally { setPending(false); }
  }
  function apply(event: FormEvent) {
    event.preventDefault();
    if (message?.trim()) void run(() => volunteerApi.apply(opportunityId, message.trim()), "봉사 신청이 접수되었습니다.", (requestError) => postingError(requestError, "신청하지 못했습니다. 이미 신청했거나 모집이 끝난 봉사일 수 있습니다."));
  }
  function withdraw() {
    if (window.confirm(applied?.status === "ACCEPTED" ? "수락된 신청입니다. 취소하면 모집한 사람에게 알림이 갑니다. 취소할까요?" : "신청을 취소할까요?")) void run(() => volunteerApi.withdraw(opportunityId), "신청을 취소했습니다.", (requestError) => postingError(requestError, "신청을 취소하지 못했습니다. 이미 시작했거나 거절된 신청일 수 있습니다."));
  }
  function close(version: number) {
    if (window.confirm("모집을 취소할까요? 신청한 사람에게 알림이 가고 되돌릴 수 없습니다.")) void run(() => volunteerApi.close(opportunityId, version), "모집을 취소했습니다.", (requestError) => editingError(requestError, "모집을 취소하지 못했습니다."));
  }

  if (error && !item) return <PageState message={error}><Link className="button button-soft" to="/volunteer">봉사 목록</Link></PageState>;
  if (!item) return <PageState loading message="봉사 기회를 불러오는 중..." />;
  const { open } = volunteerState(item);
  const upcoming = item.status !== "CLOSED" && new Date(item.startsAt).getTime() > Date.now();
  const publisher = member?.role === "MEMBER" && member.id === item.publisherMemberId;
  const example = examples.has(item.publisherMemberId);
  return (
    <BoardPage>
      <article className="post" aria-busy={loading}>
        <PostHeader board={{ label: "봉사", href: "/volunteer" }} title={item.title} meta={<><AuthorName id={item.publisherMemberId} nickname={item.authorNickname} /><span>{item.organization}</span></>} />
        <FactList facts={[["상태", <VolunteerState item={item} />], ["일시", <time dateTime={item.startsAt}>{formatDateTimeLong(item.startsAt)}</time>], ["장소", item.location], ["정원", `${item.capacity}명`]]} />
        <div className="post-body">{item.description}</div>
        {notice ? <p className="action-notice start" role="status">{notice}</p> : null}
        {actionError ? <p className="form-error" role="alert">{actionError}</p> : null}
        {example ? <p className="post-note" role="note">{EXAMPLE_NOTICE}</p> : null}
        {applied ? <OwnApplication application={applied} pending={pending} onWithdraw={upcoming ? withdraw : undefined} /> : null}
        {applied?.status === "ACCEPTED" ? <ContactMemoBox kind="VOLUNTEER" agreementId={applied.id} /> : null}
        {message !== null && open && !applied ? (
          <form className="form-box board-form" aria-label="봉사 신청" onSubmit={apply}>
            <label>신청 메시지<TextArea required rows={3} maxLength={1000} autoFocus value={message} onChange={(event) => setMessage(event.target.value)} /></label>
            <div className="form-buttons"><button className="button button-soft" type="button" onClick={() => setMessage(null)}>취소</button><button className="button button-primary" type="submit" disabled={pending}>{pending ? "신청 중..." : "신청 보내기"}</button></div>
          </form>
        ) : (
          <div className="post-actions post-actions-start">
            {open && !example && status === "anonymous" ? <Link className="button button-primary" to={`/login?next=${path}`}>로그인하고 신청하기</Link> : null}
            {open && !example && own && !applied ? <button className="button button-primary" type="button" onClick={() => setMessage("")}>신청하기</button> : null}
            {publisher && upcoming ? <button className="button button-danger" type="button" disabled={pending} onClick={() => close(item.version)}>모집 취소</button> : null}
          </div>
        )}
        <PostTools kind="VOLUNTEER" id={item.id} path={path} authorMemberId={item.publisherMemberId} editable={upcoming} onRemoved={() => navigate("/volunteer", { replace: true })} />
      </article>
      {publisher ? <VolunteerApplications opportunityId={item.id} capacity={item.capacity} answerable={upcoming} onDecided={retry} /> : null}
      <ContentComments kind="VOLUNTEER" id={item.id} authorId={item.publisherMemberId} path={path} />
    </BoardPage>
  );
}

export function VolunteerEditPage() {
  const { opportunityId = "" } = useParams();
  const { data: item, error } = useAbortableRequest<VolunteerOpportunity>((signal) => volunteerApi.detail(opportunityId, signal), [opportunityId]);
  if (error) return <PageState message="수정할 글을 불러오지 못했습니다."><Link className="button button-soft" to={`/volunteer/${opportunityId}`}>글로</Link></PageState>;
  return item ? <VolunteerFormPage item={item} /> : <PageState loading message="수정할 글을 불러오는 중..." />;
}

export function VolunteerFormPage({ item }: { item?: VolunteerOpportunity }) {
  const navigate = useNavigate();
  const [form, setForm, clearDraft] = useDraft(draftName("volunteer", item), item
    ? { title: item.title, description: item.description, organization: item.organization, location: item.location, startsAt: toDateTimeLocalValue(new Date(item.startsAt)), capacity: String(item.capacity) }
    : { title: "", description: "", organization: "", location: "", startsAt: "", capacity: "5" });
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  async function submit(event: FormEvent) {
    event.preventDefault();
    if (saving) return;
    setSaving(true); setError(null);
    try {
      const input = { ...form, startsAt: new Date(form.startsAt).toISOString(), capacity: Number(form.capacity) };
      const saved = item ? await volunteerApi.update(item.id, { ...input, version: item.version }) : await volunteerApi.create(input);
      clearDraft();
      navigate(`/volunteer/${saved.id}`, { replace: true });
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) navigate(`/login?next=/volunteer/${item ? `${item.id}/edit` : "new"}`);
      else setError(item ? editingError(requestError, "봉사 기회를 고치지 못했습니다. 일시가 지금 이후인지 확인해 주세요.") : postingError(requestError, "봉사 기회를 등록하지 못했습니다. 일시가 지금 이후인지 확인해 주세요."));
    } finally { setSaving(false); }
  }
  return (
    <MemberFormPage title={item ? "봉사 글 수정" : "봉사 글쓰기"}>
      <BoardForm onSubmit={submit} error={error} cancelHref={item ? `/volunteer/${item.id}` : "/volunteer"} onCancel={item ? clearDraft : undefined} submitLabel={item ? "수정 저장" : "등록"} pendingLabel="저장 중..." pending={saving}>
        <label>제목<input required maxLength={120} value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} /></label>
        <div className="field-pair">
          <label>기관명<input required maxLength={160} value={form.organization} onChange={(event) => setForm({ ...form, organization: event.target.value })} /></label>
          <label>장소<input required maxLength={200} value={form.location} onChange={(event) => setForm({ ...form, location: event.target.value })} /></label>
          <label>일시<DateInput required min={toDateTimeLocalValue(new Date())} type="datetime-local" value={form.startsAt} onChange={(event) => setForm({ ...form, startsAt: event.target.value })} /></label>
          <CountField label="정원" unit="명" min={1} max={100} value={form.capacity} onChange={(capacity) => setForm({ ...form, capacity })} />
        </div>
        <label>설명<TextArea required rows={4} maxLength={5000} value={form.description} onChange={(event) => setForm({ ...form, description: event.target.value })} /></label>
      </BoardForm>
    </MemberFormPage>
  );
}
