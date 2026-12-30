import { FormEvent, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { ApiError, volunteerApi, type VolunteerOpportunity } from "./api/client";
import BoardPage, { BoardHeading, Entry, ListState } from "./components/BoardPage";
import VolunteerApplications from "./VolunteerApplications";
import ContentComments from "./components/ContentComments";
import ModeratorRemoveButton from "./components/ModeratorRemoveButton";
import { ReportForm } from "./components/ReportForm";
import ExampleMark, { EXAMPLE_NOTICE } from "./components/ExampleMark";
import { useExampleMembers } from "./hooks/useExampleMembers";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTimeLong, toDateTimeLocalValue } from "./utils/date";
import { useAuth } from "./auth/AuthContext";
import { editingError, postingError } from "./utils/postingError";

const EMPTY_FORM = { title: "", description: "", organization: "", location: "", startsAt: "", capacity: "5" };

export default function VolunteerPage() {
  const navigate = useNavigate();
  const { member, status } = useAuth();
  const examples = useExampleMembers();
  const [form, setForm] = useState(EMPTY_FORM);
  const [editing, setEditing] = useState<VolunteerOpportunity | null>(null);
  const { data: items, error: requestError, loading, retry } = useAbortableRequest<VolunteerOpportunity[]>((signal) => volunteerApi.list(signal), []);
  const [pendingId, setPendingId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [reportingId, setReportingId] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [viewingId, setViewingId] = useState<string | null>(null);
  const [applying, setApplying] = useState<{ id: string; message: string } | null>(null);
  const [search, setSearch] = useSearchParams();
  const commentsId = search.get("comments");
  const [writing, setWriting] = useState(false);
  const minStartsAt = toDateTimeLocalValue(new Date());
  async function apply(event: FormEvent) {
    event.preventDefault();
    if (pendingId || !applying?.message.trim()) return;
    setPendingId(applying.id); setActionError(null); setNotice(null);
    try { await volunteerApi.apply(applying.id, applying.message.trim()); setApplying(null); setNotice("봉사 신청이 접수되었습니다."); }
    catch (requestError) { setActionError(requestError instanceof ApiError && requestError.status === 401 ? "로그인이 필요합니다." : postingError(requestError, "신청하지 못했습니다. 이미 신청했거나 모집이 끝난 봉사일 수 있습니다.")); }
    finally { setPendingId(null); }
  }
  async function create(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pendingId) return;
    setPendingId("create"); setActionError(null); setNotice(null);
    try {
      const input = { ...form, startsAt: new Date(form.startsAt).toISOString(), capacity: Number(form.capacity) };
      if (editing) await volunteerApi.update(editing.id, { ...input, version: editing.version });
      else await volunteerApi.create(input);
      setNotice(editing ? "봉사 기회를 고쳤습니다." : "봉사 기회를 등록했습니다.");
      closeForm();
      retry();
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) navigate("/login?next=/volunteer");
      else if (editing) setActionError(editingError(requestError, "봉사 기회를 고치지 못했습니다. 일시가 지금 이후인지 확인해 주세요."));
      else setActionError(postingError(requestError, "봉사 기회를 등록하지 못했습니다. 일시가 지금 이후인지 확인해 주세요."));
    } finally { setPendingId(null); }
  }
  function closeForm() { setWriting(false); setEditing(null); setForm(EMPTY_FORM); }
  function edit(item: VolunteerOpportunity) {
    setEditing(item); setWriting(true); setNotice(null); setActionError(null);
    setForm({ title: item.title, description: item.description, organization: item.organization, location: item.location, startsAt: toDateTimeLocalValue(new Date(item.startsAt)), capacity: String(item.capacity) });
    window.scrollTo?.(0, 0);
  }
  async function close(item: VolunteerOpportunity) {
    if (pendingId || !window.confirm("모집을 취소할까요? 신청한 사람에게 알림이 가고 되돌릴 수 없습니다.")) return;
    setPendingId(item.id); setActionError(null); setNotice(null);
    try { await volunteerApi.close(item.id, item.version); setNotice("모집을 취소했습니다."); retry(); }
    catch (requestError) { setActionError(editingError(requestError, "모집을 취소하지 못했습니다.")); }
    finally { setPendingId(null); }
  }
  const opportunities = items ?? [];
  const canWrite = member?.role === "MEMBER";
  return (
    <BoardPage>
      <BoardHeading title="봉사 기회" note="보호소와 단체에서 함께할 사람을 찾습니다.">
        {canWrite && !writing ? <button className="button button-primary" type="button" onClick={() => setWriting(true)}>봉사 기회 등록</button> : null}
      </BoardHeading>
      {notice ? <p className="action-notice start" role="status">{notice}</p> : null}
      {actionError ? <p className="form-error" role="alert">{actionError}</p> : null}
      {canWrite && writing ? (
        <section className="form-box">
          <h2>{editing ? "봉사 기회 수정" : "봉사 기회 등록"}</h2>
          <form className="board-form" onSubmit={create}>
            <label>제목<input required maxLength={120} value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} /></label>
            <div className="field-pair">
              <label>기관명<input required maxLength={160} value={form.organization} onChange={(event) => setForm({ ...form, organization: event.target.value })} /></label>
              <label>장소<input required maxLength={200} value={form.location} onChange={(event) => setForm({ ...form, location: event.target.value })} /></label>
              <label>일시<input required min={minStartsAt} type="datetime-local" value={form.startsAt} onChange={(event) => setForm({ ...form, startsAt: event.target.value })} /></label>
              <label>정원<input required min="1" max="100" type="number" inputMode="numeric" value={form.capacity} onChange={(event) => setForm({ ...form, capacity: event.target.value })} /></label>
            </div>
            <label>설명<textarea required rows={5} maxLength={5000} value={form.description} onChange={(event) => setForm({ ...form, description: event.target.value })} /></label>
            <div className="form-buttons"><button className="button button-soft" type="button" onClick={closeForm}>취소</button><button className="button button-primary" disabled={pendingId === "create"} type="submit">{pendingId === "create" ? "저장 중..." : editing ? "수정 저장" : "등록"}</button></div>
          </form>
        </section>
      ) : null}
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="봉사 기회를 불러오는 중..." error={requestError ? "봉사 기회를 불러오지 못했습니다." : null} onRetry={retry} empty={opportunities.length ? null : "예정된 봉사 기회가 없습니다."}>
          <ul className="entry-list" aria-label="봉사 기회 목록">
            {opportunities.map((item) => {
              const state = item.status === "FULL" ? "마감" : item.status === "CLOSED" ? "종료" : "모집 중";
              const open = state === "모집 중";
              const example = examples.has(item.publisherMemberId);
              return (
                <Entry key={item.id} title={<><ExampleMark shown={example} />{item.title}</>} state={<strong className={open ? "state-label" : "state-label ended"}>{state}</strong>}
                  meta={<><span>{item.organization}</span><span>{item.location}</span><time dateTime={item.startsAt}>{formatDateTimeLong(item.startsAt)}</time><span>정원 {item.capacity}명</span><button className="comment-action" type="button" aria-expanded={commentsId === item.id} onClick={() => setSearch(commentsId === item.id ? {} : { comments: item.id }, { replace: true })}>댓글</button>{canWrite && member.id === item.publisherMemberId ? <><button className="comment-action" type="button" aria-expanded={viewingId === item.id} onClick={() => setViewingId((current) => current === item.id ? null : item.id)}>신청자 보기</button><button className="comment-action" type="button" onClick={() => edit(item)}>수정</button><button className="comment-action comment-action-danger" type="button" onClick={() => void close(item)}>모집 취소</button></> : canWrite || status === "anonymous" ? <button className="comment-action" type="button" onClick={() => setReportingId(item.id)}>신고</button> : null}<ModeratorRemoveButton kind="VOLUNTEER" id={item.id} path="/volunteer" className="comment-action comment-action-danger" onRemoved={() => { setNotice("글을 삭제했습니다."); retry(); }} /></>}
                  actions={reportingId === item.id ? <ReportForm heading={<h2>봉사 기회 신고</h2>} targetType="VOLUNTEER" targetId={item.id} targetName="글" onMessage={setNotice} onClose={() => setReportingId(null)} />
                    : viewingId === item.id ? <VolunteerApplications opportunityId={item.id} onDecided={retry} />
                    : applying?.id === item.id ? (
                    <form className="form-box inline-form" aria-label="봉사 신청" onSubmit={apply}>
                      <label>신청 메시지<textarea required rows={3} autoFocus value={applying.message} onChange={(event) => setApplying({ id: item.id, message: event.target.value })} /></label>
                      <div className="form-buttons"><button className="button button-soft" type="button" onClick={() => setApplying(null)}>취소</button><button className="button button-primary" type="submit" disabled={Boolean(pendingId)}>{pendingId === item.id ? "신청 중..." : "신청 보내기"}</button></div>
                    </form>
                  ) : example ? <p className="post-note" role="note">{EXAMPLE_NOTICE}</p>
                    : open && canWrite && member.id !== item.publisherMemberId ? <button className="button button-soft" disabled={Boolean(pendingId)} type="button" onClick={() => setApplying({ id: item.id, message: "" })}>신청</button>
                    : open && status === "anonymous" ? <Link className="button button-soft" to="/login?next=/volunteer">로그인하고 신청하기</Link> : null}
                  below={commentsId === item.id ? <ContentComments kind="VOLUNTEER" id={item.id} path={`/volunteer?comments=${item.id}`} /> : null}>
                  {item.description}
                </Entry>
              );
            })}
          </ul>
        </ListState>
      </section>
    </BoardPage>
  );
}
