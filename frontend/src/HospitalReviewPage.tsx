import { FormEvent, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useAuth } from "./auth/AuthContext";
import { ApiError, hospitalReviewApi, type HospitalReview } from "./api/client";
import BoardPage, { BoardHeading, Entry, ListState } from "./components/BoardPage";
import BoardSearch from "./components/BoardSearch";
import ModeratorRemoveButton from "./components/ModeratorRemoveButton";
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
  const [notice, setNotice] = useState<string | null>(null);
  const { data: items, error: requestError, loading, retry } = useAbortableRequest<HospitalReview[]>((signal) => hospitalReviewApi.list(submittedQuery, signal), [submittedQuery]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (pendingAction) return;
    setPendingAction("create"); setActionError(null); setNotice(null);
    try { await hospitalReviewApi.create({ ...form, hospitalName: form.hospitalName.trim(), address: form.address.trim(), body: form.body.trim(), rating: Number(form.rating) }); setForm({ hospitalName: "", address: "", rating: "5", body: "" }); setWriting(false); setNotice("후기를 등록했습니다."); retry(); }
    catch (requestError) { if (requestError instanceof ApiError && requestError.status === 401) navigate("/login?next=/hospital-reviews"); else setActionError(requestError instanceof ApiError && requestError.status === 409 ? "같은 병원에는 한 번만 후기를 작성할 수 있습니다." : "후기를 등록하지 못했습니다."); }
    finally { setPendingAction(null); }
  }
  async function flag(id: string) {
    if (pendingAction) return;
    setPendingAction(`flag:${id}`); setActionError(null); setNotice(null);
    try { await hospitalReviewApi.flag(id, { reason: "후기 신고" }); setNotice("신고를 접수했습니다."); }
    catch (requestError) { if (requestError instanceof ApiError && requestError.status === 401) navigate("/login?next=/hospital-reviews"); else setActionError(requestError instanceof ApiError && requestError.status === 409 ? "이미 신고한 후기입니다." : "신고를 접수하지 못했습니다."); }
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
          <h2>후기 쓰기</h2>
          <form className="board-form" onSubmit={submit}>
            <div className="field-pair">
              <label>병원명<input required value={form.hospitalName} onChange={(event) => setForm({ ...form, hospitalName: event.target.value })} /></label>
              <label>평점<select value={form.rating} onChange={(event) => setForm({ ...form, rating: event.target.value })}>{[5, 4, 3, 2, 1].map((rating) => <option key={rating} value={rating}>{rating}점</option>)}</select></label>
            </div>
            <label>주소<input required value={form.address} onChange={(event) => setForm({ ...form, address: event.target.value })} /></label>
            <label>후기<textarea required rows={6} value={form.body} onChange={(event) => setForm({ ...form, body: event.target.value })} /></label>
            <div className="form-buttons"><button className="button button-soft" type="button" onClick={() => setWriting(false)}>취소</button><button className="button button-primary" disabled={pendingAction === "create"} type="submit">{pendingAction === "create" ? "등록 중..." : "후기 등록"}</button></div>
          </form>
        </section>
      ) : null}
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="병원 후기를 불러오는 중..." error={requestError ? "병원 후기를 불러오지 못했습니다." : null} onRetry={retry} empty={reviews.length ? null : submittedQuery ? "검색 결과가 없습니다. 다른 병원 이름으로 찾아보세요." : "아직 후기가 없습니다."}>
          <ul className="entry-list" aria-label="병원 후기 목록">
            {reviews.map((item) => (
              <Entry key={item.id} title={item.hospitalName} state={<span className="rating" role="img" aria-label={`5점 중 ${item.rating}점`}>{"★".repeat(item.rating)}<span>{"★".repeat(5 - item.rating)}</span></span>}
                meta={<><span>{item.address}</span><time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time><button className="comment-action" disabled={Boolean(pendingAction)} type="button" onClick={() => void flag(item.id)}>{pendingAction === `flag:${item.id}` ? "접수 중..." : "신고"}</button><ModeratorRemoveButton kind="HOSPITAL_REVIEW" id={item.id} path="/hospital-reviews" className="comment-action comment-action-danger" onRemoved={() => { setNotice("글을 삭제했습니다."); retry(); }} /></>}>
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
