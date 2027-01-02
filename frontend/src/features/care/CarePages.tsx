import { DateInput, TextArea } from "../../components/Fields";
import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { ApiError, careApi, type CareApplication, type CareAssignment, type CareFeedback, type CareRequest } from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import AuthorName from "../../components/AuthorName";
import BoardPage, { BoardHeading, DataRows, FactList, ListState, PostHeader } from "../../components/BoardPage";
import { BoardForm, MemberFormPage } from "../../components/FormPage";
import ContactMemoBox from "../../components/ContactMemoBox";
import ContentComments from "../../components/ContentComments";
import OwnApplication from "../../components/OwnApplication";
import PostTools from "../../components/PostTools";
import PageState from "../../components/PageState";
import { SectionHeading } from "../../components/PostRows";
import { MyNeighborhoodToolbar, useMyNeighborhoodFilter } from "../neighborhood/MyNeighborhoodFilter";
import NeighborhoodField, { usePostNeighborhood } from "../neighborhood/NeighborhoodField";
import WriteLink from "../../components/WriteLink";
import { useExampleMembers } from "../../hooks/useExampleMembers";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { useLoadMore } from "../../hooks/useLoadMore";
import { formatDateCompactTime, formatDateTimeLong, toDateTimeLocalValue } from "../../utils/date";
import { setDynamicSeo } from "../../utils/seo";
import { EXAMPLE_NOTICE, editingError, postingError } from "../../utils/postingError";
import { draftName, useDraft } from "../../hooks/useDraft";

const APPLICATION_LABELS: Record<CareApplication["status"], string> = { PENDING: "대기 중", ACCEPTED: "수락함", DECLINED: "거절함", WITHDRAWN: "지원 취소" };
const ASSIGNMENT_LABELS: Record<CareAssignment["status"], string> = {
  MATCHED: "약속됨",
  IN_PROGRESS: "진행 중",
  COMPLETED: "완료",
  CANCELLED_BY_REQUESTER: "요청자가 취소",
  CANCELLED_BY_CAREGIVER: "돌보미가 취소",
  ABORTED: "중단",
};

function careState(item: CareRequest, completed = false) {
  if (completed) return { label: "완료", open: false };
  if (item.status === "MATCHED") return { label: new Date(item.endsAt).getTime() <= Date.now() ? "지난 돌봄" : "약속됨", open: false };
  if (item.status === "CANCELLED") return { label: "취소", open: false };
  // Nobody can apply once the care should have started.
  if (item.status === "EXPIRED" || new Date(item.startsAt).getTime() <= Date.now()) return { label: "기간 지남", open: false };
  return { label: "모집 중", open: true };
}

function CareState({ item, completed }: { item: CareRequest; completed?: boolean }) {
  const { label, open } = careState(item, completed);
  return <strong className={open ? "state-label" : "state-label ended"}>{label}</strong>;
}

export function CareListPage() {
  const near = useMyNeighborhoodFilter();
  const { items: requests, error: requestError, loading, retry, more } = useLoadMore<CareRequest>((cursor, signal) => careApi.list({ cursor, neighborhoodId: near.neighborhoodId }, signal), [near.neighborhoodId]);
  return (
    <BoardPage>
      <BoardHeading title="돌봄 요청" note="집을 비우는 동안 돌봐 줄 이웃을 찾는 게시판입니다.">
        <WriteLink to="/care/new">글쓰기</WriteLink>
      </BoardHeading>
      <section className={near.available ? undefined : "ruled-list"} aria-busy={loading}>
        <MyNeighborhoodToolbar filter={near} />
        <ListState loading={loading} loadingText="돌봄 요청을 불러오는 중..." error={requestError ? "돌봄 요청을 불러오지 못했습니다." : null} onRetry={retry} empty={requests.length ? null : near.on ? `${near.label}로 올린 돌봄 요청이 없습니다.` : "열린 돌봄 요청이 없습니다."}>
          <DataRows label="돌봄 요청 목록" lead={{ label: "상태", width: "64px" }} columns={[{ label: "시작", width: "148px" }, { label: "장소", width: "112px" }, { label: "사례", width: "104px" }]}
            rows={requests.map((item) => ({ key: item.id, href: `/care/${item.id}`, lead: <CareState item={item} />, title: item.title, cells: [<time dateTime={item.startsAt}>{formatDateCompactTime(item.startsAt)}</time>, item.location, item.rewardHint] }))} />
        </ListState>
        {more}
      </section>
    </BoardPage>
  );
}

export function CareDetailPage() {
  const { requestId = "" } = useParams();
  const navigate = useNavigate();
  const { status: authStatus, member } = useAuth();
  const examples = useExampleMembers();
  const { data: request, error: requestError, loading, retry } = useAbortableRequest<CareRequest>((signal) => careApi.detail(requestId, signal), [requestId]);
  // Both follow the loaded request object, so a retry of the detail also reloads them.
  const { data: applications } = useAbortableRequest<CareApplication[] | null>(
    (signal) => request && member?.role === "MEMBER" && member.id === request.requesterMemberId
      ? careApi.applications(request.id, signal).catch(() => [])
      : Promise.resolve(null),
    [request, member?.id, member?.role],
  );
  // An active or completed assignment keeps the request MATCHED; ending it early cancels the request or opens it again.
  const { data: assignment } = useAbortableRequest<CareAssignment | null>(
    (signal) => request?.status === "MATCHED" && member?.role === "MEMBER"
      ? careApi.assignment(request.id, signal).catch(() => null)
      : Promise.resolve(null),
    [request, member?.id, member?.role],
  );
  const { data: own } = useAbortableRequest(
    async (signal) => request && member?.role === "MEMBER" && member.id !== request.requesterMemberId
      ? { application: await careApi.ownApplication(request.id, signal).catch(() => undefined) }
      : null,
    [request, member?.id, member?.role],
  );
  const applied = own?.application && own.application.status !== "WITHDRAWN" ? own.application : null;
  const { data: feedbacks, retry: reloadFeedbacks } = useAbortableRequest<CareFeedback[] | null>(
    (signal) => assignment?.status === "COMPLETED" ? careApi.feedbacks(assignment.id, signal).catch(() => []) : Promise.resolve(null),
    [assignment],
  );
  const wrote = feedbacks?.some((item) => item.authorMemberId === member?.id);
  const [message, setMessage] = useState("");
  const [feedback, setFeedback] = useState<string | null>(null);
  const [pendingAction, setPendingAction] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "돌봄 요청을 찾을 수 없습니다." : requestError ? "돌봄 요청을 불러오지 못했습니다." : null;
  useEffect(() => {
    if (request) setDynamicSeo({ title: request.title, description: request.description, canonicalPath: `/care/${request.id}` });
    else if (requestError) setDynamicSeo({ title: "페이지를 찾을 수 없습니다", description: error ?? "돌봄 요청을 불러오지 못했습니다.", canonicalPath: `/care/${requestId}`, indexable: false });
  }, [error, request, requestError, requestId]);

  const owner = member?.role === "MEMBER" && member.id === request?.requesterMemberId;
  const started = request ? new Date(request.startsAt).getTime() <= Date.now() : false;

  async function apply(event: FormEvent) {
    event.preventDefault();
    if (!message.trim() || pendingAction) return;
    setPendingAction("apply"); setActionError(null); setNotice(null);
    try { await careApi.apply(requestId, message.trim()); setMessage(""); setNotice("지원이 등록되었습니다."); retry(); }
    catch (requestError) { setActionError(requestError instanceof ApiError && requestError.status === 401 ? "로그인이 필요합니다." : postingError(requestError, "지원하지 못했습니다. 이미 지원했거나 모집이 끝난 요청일 수 있습니다.")); }
    finally { setPendingAction(null); }
  }
  async function withdraw() {
    if (pendingAction || !window.confirm("지원을 취소할까요?")) return;
    setPendingAction("withdraw"); setActionError(null); setNotice(null);
    try { await careApi.withdraw(requestId); setNotice("지원을 취소했습니다."); retry(); }
    catch { setActionError("지원을 취소하지 못했습니다. 이미 답이 왔을 수 있습니다."); }
    finally { setPendingAction(null); }
  }
  async function accept(application: CareApplication) {
    if (pendingAction) return;
    setPendingAction(`accept:${application.id}`); setActionError(null); setNotice(null);
    try { await careApi.accept(requestId, application.id, application.version); setNotice("돌봄 제공자를 수락했습니다."); retry(); }
    catch { setActionError("지원자를 수락하지 못했습니다."); }
    finally { setPendingAction(null); }
  }
  async function decline(application: CareApplication) {
    if (pendingAction) return;
    setPendingAction(`decline:${application.id}`); setActionError(null); setNotice(null);
    try { await careApi.decline(requestId, application.id, application.version); setNotice("지원을 거절했습니다."); retry(); }
    catch { setActionError("지원을 거절하지 못했습니다. 새로고침한 뒤 다시 시도해 주세요."); }
    finally { setPendingAction(null); }
  }
  async function cancelRequest() {
    if (!request || pendingAction || !window.confirm("돌봄 요청을 취소할까요? 지원한 사람에게 알림이 가고 되돌릴 수 없습니다.")) return;
    setPendingAction("cancel"); setActionError(null); setNotice(null);
    try { await careApi.cancel(request.id, request.version); setNotice("돌봄 요청을 취소했습니다."); retry(); }
    catch (requestError) { setActionError(editingError(requestError, "돌봄 요청을 취소하지 못했습니다.")); }
    finally { setPendingAction(null); }
  }
  async function transition(status: CareAssignment["status"]) {
    if (!assignment || pendingAction) return;
    setPendingAction(status); setActionError(null); setNotice(null);
    try { await careApi.transition(assignment.id, status, assignment.version); setNotice("돌봄 상태를 변경했습니다."); retry(); }
    catch { setActionError("돌봄 상태를 변경하지 못했습니다."); }
    finally { setPendingAction(null); }
  }
  function cancelAssignment() {
    const effect = owner ? "요청도 함께 취소되고" : started ? "요청한 사람에게 알림이 가고" : "요청한 사람에게 알림이 가고 다시 모집하며,";
    if (window.confirm(`돌봄을 취소할까요? ${effect} 되돌릴 수 없습니다.`)) {
      void transition(owner ? "CANCELLED_BY_REQUESTER" : "CANCELLED_BY_CAREGIVER");
    }
  }
  async function leaveFeedback(event: FormEvent) {
    event.preventDefault();
    if (!assignment || !feedback?.trim() || pendingAction) return;
    setPendingAction("feedback"); setActionError(null); setNotice(null);
    try { await careApi.feedback(assignment.id, feedback.trim()); setFeedback(null); setNotice("후기를 등록했습니다."); reloadFeedbacks(); }
    catch (requestError) { setActionError(postingError(requestError, "후기를 등록하지 못했습니다.")); }
    finally { setPendingAction(null); }
  }

  if (error && !request) return <PageState message={error}><Link className="button button-soft" to="/care">돌봄 목록</Link></PageState>;
  if (!request || loading) return <PageState loading message="돌봄 요청을 불러오는 중..." />;
  const { open } = careState(request);
  const example = examples.has(request.requesterMemberId);
  const unfinished = assignment?.status === "MATCHED" || assignment?.status === "IN_PROGRESS";
  return (
    <BoardPage>
      <article className="post">
        <PostHeader board={{ label: "돌봄", href: "/care" }} title={request.title} meta={<><AuthorName id={request.requesterMemberId} nickname={request.authorNickname} /><time dateTime={request.createdAt}>{formatDateTimeLong(request.createdAt)}</time></>} />
        <FactList facts={[
          ["상태", <CareState item={request} completed={assignment?.status === "COMPLETED"} />],
          ["시작", <time dateTime={request.startsAt}>{formatDateTimeLong(request.startsAt)}</time>],
          ["종료", <time dateTime={request.endsAt}>{formatDateTimeLong(request.endsAt)}</time>],
          ["장소", request.location], ...(request.neighborhoodName ? [["동네", request.neighborhoodName] as const] : []),
          ...(request.rewardHint ? [["사례", request.rewardHint] as const] : []),
        ]} />
        <div className="post-body">{request.description}</div>
        {example ? <p className="post-note" role="note">{EXAMPLE_NOTICE}</p> : null}
        {open && !example && authStatus === "anonymous" ? <div className="post-actions post-actions-start"><Link className="button button-primary" to={`/login?next=/care/${request.id}`}>로그인하고 지원하기</Link></div> : null}
        {owner && request.status === "OPEN" && !open ? <p className="post-note" role="note">시작 시각이 지나 모집이 끝났습니다. 아래 "수정"에서 날짜를 고치면 다시 모집합니다.</p> : null}
        {owner && request.status === "OPEN" ? <div className="post-actions post-actions-start"><button className="button button-danger" type="button" disabled={Boolean(pendingAction)} onClick={() => void cancelRequest()}>요청 취소</button></div> : null}
        {notice ? <p className="action-notice start" role="status">{notice}</p> : null}
        {actionError ? <p className="form-error" role="alert">{actionError}</p> : null}
        <PostTools kind="CARE_REQUEST" id={request.id} path={`/care/${request.id}`} authorMemberId={request.requesterMemberId} editable={request.status === "OPEN"} onRemoved={() => navigate("/care", { replace: true })} />
      </article>
      {member?.role === "MEMBER" && assignment ? (
        <section>
          <SectionHeading title="돌봄 진행" />
          <FactList facts={[["진행 상태", <strong className="state-label">{ASSIGNMENT_LABELS[assignment.status]}</strong>]]} />
          <div className="post-actions post-actions-start section-actions">
            {unfinished && started ? <button className="button button-primary" type="button" disabled={Boolean(pendingAction)} onClick={() => { if (window.confirm("돌봄을 완료로 표시할까요? 상대에게 알림이 가고 되돌릴 수 없습니다.")) void transition("COMPLETED"); }}>완료 처리</button> : null}
            {unfinished ? <button className="button button-danger" type="button" disabled={Boolean(pendingAction)} onClick={cancelAssignment}>돌봄 취소</button> : null}
            {feedbacks && !wrote && feedback === null ? <button className="button button-soft" type="button" disabled={Boolean(pendingAction)} onClick={() => setFeedback("")}>후기 쓰기</button> : null}
          </div>
          {unfinished && !started ? <p className="section-note">돌봄이 시작된 뒤에 완료로 표시할 수 있습니다.</p> : null}
          {unfinished ? <ContactMemoBox kind="CARE" agreementId={assignment.id} /> : null}
          {feedbacks?.length ? (
            <ul className="entry-list" aria-label="돌봄 후기 목록">
              {feedbacks.map((item) => (
                <li key={item.id}>
                  <p className="comment-meta"><strong>{item.authorMemberId === member.id ? "내 후기" : owner ? "돌보미의 후기" : "요청한 사람의 후기"}</strong><time dateTime={item.createdAt}>{formatDateTimeLong(item.createdAt)}</time></p>
                  <p className="entry-body">{item.body}</p>
                </li>
              ))}
            </ul>
          ) : null}
          {assignment.status === "COMPLETED" && feedback !== null ? (
            <form className="form-box inline-form" aria-label="돌봄 후기" onSubmit={leaveFeedback}>
              <label>돌봄 후기<TextArea required rows={3} maxLength={2000} autoFocus value={feedback} onChange={(event) => setFeedback(event.target.value)} /></label>
              <div className="form-buttons"><button className="button button-soft" type="button" onClick={() => setFeedback(null)}>취소</button><button className="button button-primary" type="submit" disabled={Boolean(pendingAction)}>{pendingAction === "feedback" ? "등록 중..." : "후기 등록"}</button></div>
            </form>
          ) : null}
        </section>
      ) : null}
      {applied ? <OwnApplication application={applied} pending={Boolean(pendingAction)} onWithdraw={open ? () => void withdraw() : undefined} /> : null}
      {open && !example && own && !applied ? (
        <form className="form-box inline-form" aria-label="돌봄 지원" onSubmit={apply}>
          <h2>지원하기</h2>
          <label>지원 메시지<TextArea required rows={3} maxLength={2000} placeholder="돌봄 경험이나 가능한 시간을 적어 주세요" value={message} onChange={(event) => setMessage(event.target.value)} /></label>
          <div className="form-buttons"><button className="button button-primary" disabled={pendingAction === "apply"} type="submit">{pendingAction === "apply" ? "보내는 중..." : "지원 보내기"}</button></div>
        </form>
      ) : null}
      {owner ? (
        <section aria-busy={!applications}>
          {applications ? <SectionHeading title={`지원자 ${applications.length}명`} /> : <p className="list-state" role="status">지원자를 불러오는 중...</p>}
          {applications && !applications.length ? <p className="list-state">아직 지원한 사람이 없습니다.</p> : null}
          {applications?.length ? (
            <ul className="entry-list">
              {applications.map((application) => (
                <li key={application.id}>
                  <p className="comment-meta"><Link to={`/members/${application.applicantMemberId}`}>{application.applicantNickname}</Link><strong>{APPLICATION_LABELS[application.status]}</strong><time dateTime={application.createdAt}>{formatDateTimeLong(application.createdAt)}</time></p>
                  <p className="entry-body">{application.message}</p>
                  {open && application.status === "PENDING" ? <div className="entry-actions"><button className="button button-primary" disabled={Boolean(pendingAction)} type="button" onClick={() => { if (window.confirm(`${application.applicantNickname}님의 지원을 수락할까요? 다른 지원은 모두 거절됩니다.`)) void accept(application); }}>{pendingAction === `accept:${application.id}` ? "수락 중..." : "수락"}</button><button className="button button-soft" disabled={Boolean(pendingAction)} type="button" onClick={() => { if (window.confirm(`${application.applicantNickname}님의 지원을 거절할까요? 되돌릴 수 없습니다.`)) void decline(application); }}>거절</button></div> : null}
                </li>
              ))}
            </ul>
          ) : null}
        </section>
      ) : null}
      <ContentComments kind="CARE_REQUEST" id={request.id} authorId={request.requesterMemberId} path={`/care/${request.id}`} />
    </BoardPage>
  );
}

export function CareEditPage() {
  const { requestId = "" } = useParams();
  const { data: item, error } = useAbortableRequest<CareRequest>((signal) => careApi.detail(requestId, signal), [requestId]);
  if (error) return <PageState message="수정할 요청을 불러오지 못했습니다."><Link className="button button-soft" to={`/care/${requestId}`}>요청으로</Link></PageState>;
  return item ? <CareFormPage item={item} /> : <PageState loading message="수정할 요청을 불러오는 중..." />;
}

export function CareFormPage({ item }: { item?: CareRequest }) {
  const navigate = useNavigate();
  const [form, setForm, clearDraft] = useDraft(draftName("care", item), item ? { title: item.title, description: item.description, location: item.location, startsAt: toDateTimeLocalValue(new Date(item.startsAt)), endsAt: toDateTimeLocalValue(new Date(item.endsAt)), rewardHint: item.rewardHint ?? "" } : { title: "", description: "", location: "", startsAt: "", endsAt: "", rewardHint: "" });
  const [neighborhoodId, setNeighborhoodId] = usePostNeighborhood(item ? item.neighborhoodId ?? null : undefined);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  async function submit(event: FormEvent) { event.preventDefault(); if (saving) return; setSaving(true); setError(null); try { const input = { ...form, neighborhoodId: neighborhoodId || null, startsAt: new Date(form.startsAt).toISOString(), endsAt: new Date(form.endsAt).toISOString() }; if (item) { await careApi.update(item.id, { ...input, version: item.version }); clearDraft(); navigate(`/care/${item.id}`, { replace: true }); } else { const created = await careApi.create(input); clearDraft(); navigate(`/care/${created.id}`, { replace: true }); } } catch (requestError) { if (requestError instanceof ApiError && requestError.status === 401) navigate(`/login?next=${item ? `/care/${item.id}/edit` : "/care/new"}`); else if (item) setError(editingError(requestError, "요청을 고치지 못했습니다. 시작 시각이 지금 이후인지, 종료 시각이 시작보다 늦은지 확인해 주세요.")); else setError(postingError(requestError, "요청을 등록하지 못했습니다. 시작 시각이 지금 이후인지, 종료 시각이 시작보다 늦은지 확인해 주세요.")); } finally { setSaving(false); } }
  return (
    <MemberFormPage title={item ? "돌봄 글 수정" : "돌봄 글쓰기"} note="장소는 누구나 볼 수 있습니다. 상세 주소는 적지 마세요.">
      <BoardForm onSubmit={submit} error={error} cancelHref={item ? `/care/${item.id}` : "/care"} onCancel={item ? clearDraft : undefined} submitLabel={item ? "수정 저장" : "등록"} pendingLabel={item ? "저장 중..." : "등록 중..."} pending={saving}>
        <label>제목<input required maxLength={120} value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} /></label>
        <div className="field-pair">
          <label>시작 시각<DateInput required min={toDateTimeLocalValue(new Date())} type="datetime-local" value={form.startsAt} onChange={(event) => setForm({ ...form, startsAt: event.target.value })} /></label>
          <label>종료 시각<DateInput required min={form.startsAt || toDateTimeLocalValue(new Date())} type="datetime-local" value={form.endsAt} onChange={(event) => setForm({ ...form, endsAt: event.target.value })} /></label>
        </div>
        <NeighborhoodField value={neighborhoodId} onChange={setNeighborhoodId} />
        <label>장소<input required maxLength={200} placeholder="예: 마포구 합정동" value={form.location} onChange={(event) => setForm({ ...form, location: event.target.value })} /></label>
        <label>사례 (선택)<input maxLength={200} placeholder="예: 하루 2만원, 간식 나눔" value={form.rewardHint} onChange={(event) => setForm({ ...form, rewardHint: event.target.value })} /></label>
        <label>설명<TextArea required rows={4} maxLength={5000} placeholder="동물의 나이와 성격, 먹이와 산책 방법을 적어 주세요" value={form.description} onChange={(event) => setForm({ ...form, description: event.target.value })} /></label>
      </BoardForm>
    </MemberFormPage>
  );
}
