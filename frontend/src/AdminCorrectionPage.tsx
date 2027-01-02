import { TextArea } from "./components/Fields";
import { useState, type ReactNode } from "react";
import { Link } from "react-router-dom";
import { inquiryApi, type Inquiry } from "./api/client";
import AdminPage, { ReviewState, useModeratorRedirect, useSaveFailure } from "./components/AdminPage";
import { Entry, ListState, ListTabs } from "./components/BoardPage";
import { Answer } from "./MyInquiriesPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { useDraft } from "./hooks/useDraft";
import { formatDateTime } from "./utils/date";

const SHOWN = [["ALL", "전체"], ["OPEN", "대기"]] as const;
const MAIL_STATES = { WAITING: "메일을 보내는 중입니다. 잠시 뒤 새로고침하면 결과가 나옵니다.", SENT: "메일로 보냈습니다.", FAILED: "메일을 보내지 못했습니다." };

export default function AdminCorrectionPage() {
  const { data, error, loading, retry } = useAbortableRequest<Inquiry[]>((signal) => inquiryApi.list(signal), []);
  const [handled, setHandled] = useState<Record<string, Inquiry>>({});
  // A draft has fixed fields, so the answers of all the inquiries share one.
  const [{ all }, setAll] = useDraft("admin-answers", { all: "{}" });
  const answers = JSON.parse(all) as Record<string, string>;
  function setAnswer(id: string, text: string) {
    const next = { ...answers };
    if (text) next[id] = text; else delete next[id];
    setAll({ all: JSON.stringify(next) });
  }
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState<ReactNode>(null);
  const saveFailure = useSaveFailure();
  useModeratorRedirect(error);
  const [shown, setShown] = useState<"ALL" | "OPEN">("ALL");
  // One that was just handled stays, so that its answer and the state of the mail can be read.
  const items = (data ?? []).filter((item) => shown === "ALL" || item.status === "OPEN").map((item) => handled[item.id] ?? item);

  async function handle({ id, answerable }: Inquiry, status: "REVIEWED" | "REJECTED") {
    if (pending || (answerable && !answers[id]?.trim() && !window.confirm("답변 없이 끝낼까요? 끝낸 뒤에는 답변을 적을 수 없습니다."))) return;
    setPending(true); setActionError(null);
    try { const saved = await inquiryApi.handle(id, status, answers[id]?.trim() || undefined); setHandled((current) => ({ ...current, [id]: saved })); setAnswer(id, ""); }
    catch (requestError) { setActionError(saveFailure(requestError, "처리하지 못했습니다. 새로고침한 뒤 다시 시도해 주세요.")); }
    finally { setPending(false); }
  }

  async function mailAgain(id: string) {
    if (pending) return;
    setPending(true); setActionError(null);
    try { const saved = await inquiryApi.mailAgain(id); setHandled((current) => ({ ...current, [id]: saved })); }
    catch (requestError) { setActionError(saveFailure(requestError, "메일을 다시 보내지 못했습니다. 새로고침한 뒤 다시 시도해 주세요.")); }
    finally { setPending(false); }
  }

  return (
    <AdminPage title="문의·정정" note="답변을 적고 처리하면 회원이 알림과 내 문의에서 읽습니다. 이메일을 적은 비회원에게는 답변을 메일로 보냅니다." error={actionError}>
      <section aria-busy={loading}>
        <ListTabs label="문의 상태" tabs={SHOWN} value={shown} onChange={setShown} />
        <ListState loading={loading} loadingText="문의를 불러오는 중..." error={error ? "문의를 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : shown === "OPEN" ? "대기 중인 문의가 없습니다." : "받은 문의가 없습니다."}>
          <ul className="entry-list" aria-label="문의 목록">
            {items.map((item) => (
              <Entry key={item.id} title={item.title} state={<ReviewState status={item.status} rejected="반영 안 함" />}
                meta={<><span>{item.kind === "INQUIRY" ? "문의" : "정정"}</span><time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>{item.memberId ? <Link to={`/admin/members/${item.memberId}`}>{item.memberNickname ?? "회원"}</Link> : <span>비회원</span>}</>}
                below={item.answer ? <><Answer text={item.answer} />{item.replyStatus ? <p className="field-help">{MAIL_STATES[item.replyStatus]}</p> : null}{item.replyStatus === "FAILED" && item.answerable ? <div className="entry-actions"><button className="button button-soft" type="button" disabled={pending} onClick={() => void mailAgain(item.id)}>메일 다시 보내기</button></div> : null}</> : item.status === "OPEN" ? <>
                  {item.answerable ? <label className="inquiry-reply">{item.memberId ? "답변 (선택)" : "메일로 보낼 답변 (선택)"}<TextArea rows={3} maxLength={2000} value={answers[item.id] ?? ""} onChange={(event) => setAnswer(item.id, event.target.value)} /></label> : null}
                  <div className="entry-actions"><button className="button button-primary" type="button" disabled={pending} onClick={() => void handle(item, "REVIEWED")}>처리 완료</button><button className="button button-soft" type="button" disabled={pending} onClick={() => void handle(item, "REJECTED")}>반영 안 함</button></div>
                </> : undefined}>{item.body}</Entry>
            ))}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
