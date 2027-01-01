import type { CareApplication, VolunteerApplication } from "../api/client";
import { formatDateTimeLong } from "../utils/date";

const LABELS: Record<CareApplication["status"], string> = { PENDING: "답변 대기", ACCEPTED: "수락됨", DECLINED: "거절됨", WITHDRAWN: "신청 취소" };

/** What the member sent to the author of this post and how it was answered. */
export default function OwnApplication({ application, pending, onWithdraw }: { application: CareApplication | VolunteerApplication; pending: boolean; onWithdraw?: () => void }) {
  return (
    <section className="form-box" aria-label="내 신청">
      <p className="comment-meta"><strong>내 신청</strong><span>{LABELS[application.status]}</span><time dateTime={application.createdAt}>{formatDateTimeLong(application.createdAt)}</time></p>
      <p className="entry-body">{application.message}</p>
      {["PENDING", "ACCEPTED"].includes(application.status) && onWithdraw ? <div className="entry-actions"><button className="button button-soft" type="button" disabled={pending} onClick={onWithdraw}>신청 취소</button></div> : null}
    </section>
  );
}
