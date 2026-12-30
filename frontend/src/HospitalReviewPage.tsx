import { FormEvent, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useAuth } from "./auth/AuthContext";
import { ApiError, hospitalReviewApi, type HospitalReview } from "./api/client";
import BoardPage, { BoardHeading, Entry, ListState } from "./components/BoardPage";
import BoardSearch from "./components/BoardSearch";
import ModeratorRemoveButton from "./components/ModeratorRemoveButton";
import { ReportForm } from "./components/ReportForm";
import { editingError, postingError } from "./utils/postingError";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatListTime } from "./utils/date";

export default function HospitalReviewPage() {
  const navigate = useNavigate();
  const { member, status } = useAuth();
  const [writing, setWriting] = useState(false);
  const [submittedQuery, setSubmittedQuery] = useState("");
  const [form, setForm] = useState({ hospitalName: "", address: "", rating: "5", body: "" });
  const [pendingAction, setPendingAction] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [editing, setEditing] = useState<HospitalReview | null>(null);
  const [reportingId, setReportingId] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const { data: items, error: requestError, loading, retry } = useAbortableRequest<HospitalReview[]>((signal) => hospitalReviewApi.list(submittedQuery, signal), [submittedQuery]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (pendingAction) return;
    setPendingAction("create"); setActionError(null); setNotice(null);
    try {
      const input = { hospitalName: form.hospitalName.trim(), address: form.address.trim(), body: form.body.trim(), rating: Number(form.rating) };
      if (editing) await hospitalReviewApi.update(editing.id, { ...input, version: editing.version });
      else await hospitalReviewApi.create(input);
      setNotice(editing ? "후기를 고쳤습니다." : "후기를 등록했습니다."); closeForm(); retry();
    }
    catch (requestError) { if (requestError instanceof ApiError && requestError.status === 401) navigate("/login?next=/hospital-reviews"); else if (editing) setActionError(editingError(requestError, "후기를 고치지 못했습니다.")); else setActionError(requestError instanceof ApiError && requestError.status === 409 ? "같은 병원에는 한 번만 후기를 작성할 수 있습니다." : postingError(requestError, "후기를 등록하지 못했습니다.")); }
    finally { setPendingAction(null); }
  }
  function closeForm() { setWriting(false); setEditing(null); setForm({ hospitalName: "", address: "", rating: "5", body: "" }); }
  function edit(item: HospitalReview) {
    setEditing(item); setWriting(true); setNotice(null); setActionError(null);
    setForm({ hospitalName: item.hospitalName, address: item.address, rating: String(item.rating), body: item.body });
    window.scrollTo?.(0, 0);
  }
  async function remove(item: HospitalReview) {
    if (pendingAction || !window.confirm("이 후기를 삭제할까요? 되돌릴 수 없습니다.")) return;
    setPendingAction(item.id); setActionError(null); setNotice(null);
    try { await hospitalReviewApi.remove(item.id); if (editing?.id === item.id) closeForm(); setNotice("후기를 삭제했습니다."); retry(); }
    catch { setActionError("후기를 삭제하지 못했습니다."); }
    finally { setPendingAction(null); }
  }
  const reviews = items ?? [];
  const canWrite = member?.role === "MEMBER";
  return (
    <BoardPage>
      <BoardHeading title="동물병원 후기" note="직접 다녀온 병원의 진료와 응대를 적는 게시판입니다.">
        {canWrite && !writing ? <button className="button button-primary" type="button" onClick={() => setWriting(true)}>후기 쓰기</button> : null}
        {status === "anonymous" ? <Link className="button button-primary" to="/login?next=/hospital-reviews">로그인하고 후기 쓰기</Link> : null}
      </BoardHeading>
      {notice ? <p className="action-notice start" role="status">{notice}</p> : null}
      {actionError ? <p className="form-error" role="alert">{actionError}</p> : null}
      {canWrite && writing ? (
        <section className="form-box">
          <h2>{editing ? "후기 수정" : "후기 쓰기"}</h2>
          <form className="board-form" onSubmit={submit}>
            <div className="field-pair">
              <label>병원명<input required value={form.hospitalName} onChange={(event) => setForm({ ...form, hospitalName: event.target.value })} /></label>
              <label>평점<select value={form.rating} onChange={(event) => setForm({ ...form, rating: event.target.value })}>{[5, 4, 3, 2, 1].map((rating) => <option key={rating} value={rating}>{rating}점</option>)}</select></label>
            </div>
            <label>주소<input required value={form.address} onChange={(event) => setForm({ ...form, address: event.target.value })} /></label>
            <label>후기<textarea required rows={6} value={form.body} onChange={(event) => setForm({ ...form, body: event.target.value })} /></label>
            <div className="form-buttons"><button className="button button-soft" type="button" onClick={closeForm}>취소</button><button className="button button-primary" disabled={pendingAction === "create"} type="submit">{pendingAction === "create" ? "저장 중..." : editing ? "수정 저장" : "후기 등록"}</button></div>
          </form>
        </section>
      ) : null}
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="병원 후기를 불러오는 중..." error={requestError ? "병원 후기를 불러오지 못했습니다." : null} onRetry={retry} empty={reviews.length ? null : submittedQuery ? "검색 결과가 없습니다. 다른 병원 이름으로 찾아보세요." : "아직 후기가 없습니다."}>
          <ul className="entry-list" aria-label="병원 후기 목록">
            {reviews.map((item) => (
              <Entry key={item.id} title={item.hospitalName} state={<span className="rating" role="img" aria-label={`5점 중 ${item.rating}점`}>{"★".repeat(item.rating)}<span>{"★".repeat(5 - item.rating)}</span></span>}
                meta={<><span>{item.address}</span><time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time>{canWrite && member.id === item.authorMemberId ? <><button className="comment-action" type="button" onClick={() => edit(item)}>수정</button><button className="comment-action comment-action-danger" type="button" onClick={() => void remove(item)}>삭제</button></> : null}{status === "anonymous" || (canWrite && member.id !== item.authorMemberId) ? <button className="comment-action" type="button" onClick={() => setReportingId(item.id)}>신고</button> : null}<ModeratorRemoveButton kind="HOSPITAL_REVIEW" id={item.id} path="/hospital-reviews" className="comment-action comment-action-danger" onRemoved={() => { setNotice("글을 삭제했습니다."); retry(); }} /></>}
                actions={reportingId === item.id ? <ReportForm heading={<h2>후기 신고</h2>} targetType="HOSPITAL_REVIEW" targetId={item.id} targetName="후기" onMessage={setNotice} onClose={() => setReportingId(null)} /> : null}>
                {item.body}
              </Entry>
            ))}
          </ul>
        </ListState>
        <BoardSearch label="동물병원 후기 검색" inputLabel="병원 검색" query={submittedQuery} onSearch={setSubmittedQuery} />
      </section>
    </BoardPage>
  );
}
