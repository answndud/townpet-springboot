import { useState } from "react";
import { Link } from "react-router-dom";
import { inquiryApi, type Inquiry } from "./api/client";
import AdminPage, { ReviewState, useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { Answer } from "./MyInquiriesPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

export default function AdminCorrectionPage() {
  const { data, error, loading, retry } = useAbortableRequest<Inquiry[]>((signal) => inquiryApi.list(signal), []);
  const [handled, setHandled] = useState<Record<string, Inquiry>>({});
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  useModeratorRedirect(error);
  const items = (data ?? []).map((item) => handled[item.id] ?? item);

  async function handle(id: string, status: "REVIEWED" | "REJECTED") {
    if (pending) return;
    setPending(true); setActionError(null);
    try { const saved = await inquiryApi.handle(id, status, answers[id]?.trim() || undefined); setHandled((current) => ({ ...current, [id]: saved })); }
    catch { setActionError("처리하지 못했습니다. 새로고침한 뒤 다시 시도해 주세요."); }
    finally { setPending(false); }
  }

  return (
    <AdminPage title="문의·정정" note="답변을 적고 처리하면 회원이 알림과 내 문의에서 읽습니다. 비회원에게는 답변을 보낼 수 없습니다." error={actionError}>
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="문의를 불러오는 중..." error={error ? "문의를 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "받은 문의가 없습니다."}>
          <ul className="entry-list" aria-label="문의 목록">
            {items.map((item) => (
              <Entry key={item.id} title={item.title} state={<ReviewState status={item.status} />}
                meta={<><span>{item.kind === "INQUIRY" ? "문의" : "정정"}</span><time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>{item.memberId ? <Link to={`/admin/members/${item.memberId}`}>{item.memberNickname ?? "회원"}</Link> : <span>비회원</span>}</>}
                below={item.answer ? <Answer text={item.answer} /> : item.status === "OPEN" ? <>
                  {item.memberId ? <label className="inquiry-reply">답변 (선택)<textarea rows={3} maxLength={2000} value={answers[item.id] ?? ""} onChange={(event) => setAnswers((current) => ({ ...current, [item.id]: event.target.value }))} /></label> : null}
                  <div className="entry-actions"><button className="button button-primary" type="button" disabled={pending} onClick={() => void handle(item.id, "REVIEWED")}>처리 완료</button><button className="button button-soft" type="button" disabled={pending} onClick={() => void handle(item.id, "REJECTED")}>반영 안 함</button></div>
                </> : undefined}>{item.body}</Entry>
            ))}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
