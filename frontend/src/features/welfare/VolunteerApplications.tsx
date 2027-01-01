import { useState } from "react";
import { Link } from "react-router-dom";
import { volunteerApi, type VolunteerApplication } from "../../api/client";
import { ListState } from "../../components/BoardPage";
import ContactMemoBox from "../../components/ContactMemoBox";
import { SectionHeading } from "../../components/PostRows";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { formatDateTimeLong } from "../../utils/date";

const LABELS = { PENDING: "답변 대기", ACCEPTED: "수락", DECLINED: "거절", WITHDRAWN: "신청 취소" };

/** Shown to the publisher only; the server refuses everyone else. */
export default function VolunteerApplications({ opportunityId, capacity, answerable, onDecided }: { opportunityId: string; capacity: number; answerable: boolean; onDecided: () => void }) {
  const { data, error, loading, retry } = useAbortableRequest<VolunteerApplication[]>((signal) => volunteerApi.applications(opportunityId, signal), [opportunityId]);
  const [pending, setPending] = useState(false);
  const [failed, setFailed] = useState(false);
  const [memoOf, setMemoOf] = useState<string | null>(null);
  const accepted = data?.filter((item) => item.status === "ACCEPTED").length ?? 0;
  const full = accepted >= capacity;
  async function decide(id: string, status: "ACCEPTED" | "DECLINED") {
    if (pending) return;
    setPending(true); setFailed(false);
    try { await volunteerApi.decide(opportunityId, id, status); retry(); onDecided(); }
    catch { setFailed(true); }
    finally { setPending(false); }
  }
  return (
    <section aria-busy={loading}>
      <SectionHeading title={data?.length ? `신청자 (수락 ${accepted}/${capacity}명)` : "신청자"} />
      {answerable && full && data?.some((item) => item.status === "PENDING") ? <p className="field-help">정원이 찼습니다. 수락을 취소하거나 정원을 늘리면 더 수락할 수 있습니다.</p> : null}
      {failed ? <p className="form-error" role="alert">답변을 저장하지 못했습니다. 새로고침한 뒤 다시 시도해 주세요.</p> : null}
      <ListState loading={loading && !data} loadingText="신청자를 불러오는 중..." error={error ? "신청자를 불러오지 못했습니다." : null} onRetry={retry} empty={data?.length ? null : "아직 신청한 사람이 없습니다."}>
        <ul className="entry-list" aria-label="신청자 목록">
          {data?.map((item) => (
            <li key={item.id}>
              <p className="comment-meta"><Link to={`/members/${item.applicantMemberId}`}>{item.applicantNickname}</Link><strong>{LABELS[item.status]}</strong><time dateTime={item.createdAt}>{formatDateTimeLong(item.createdAt)}</time></p>
              <p className="entry-body">{item.message}</p>
              {answerable && item.status === "PENDING" ? <div className="entry-actions"><button className="button button-primary" type="button" disabled={pending || full} onClick={() => { if (window.confirm(`${item.applicantNickname}님의 신청을 수락할까요? 알림이 갑니다.`)) void decide(item.id, "ACCEPTED"); }}>수락</button><button className="button button-soft" type="button" disabled={pending} onClick={() => { if (window.confirm(`${item.applicantNickname}님의 신청을 거절할까요? 되돌릴 수 없습니다.`)) void decide(item.id, "DECLINED"); }}>거절</button></div> : null}
              {item.status === "ACCEPTED" ? <div className="entry-actions"><button className="button button-soft" type="button" aria-expanded={memoOf === item.id} onClick={() => setMemoOf(memoOf === item.id ? null : item.id)}>연락 메모</button>{answerable ? <button className="button button-soft" type="button" disabled={pending} onClick={() => { if (window.confirm(`${item.applicantNickname}님의 수락을 취소할까요? 알림이 가고, 이 사람을 다시 수락할 수 없습니다.`)) void decide(item.id, "DECLINED"); }}>수락 취소</button> : null}</div> : null}
              {memoOf === item.id ? <ContactMemoBox kind="VOLUNTEER" agreementId={item.id} missing="봉사가 끝났거나 취소되어 메모를 볼 수 없습니다." /> : null}
            </li>
          ))}
        </ul>
      </ListState>
    </section>
  );
}
