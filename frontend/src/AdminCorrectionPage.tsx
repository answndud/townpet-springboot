import { useState } from "react";
import { inquiryApi, type Inquiry } from "./api/client";
import AdminPage, { ReviewState, useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

export default function AdminCorrectionPage() {
  const { data, error, loading, retry } = useAbortableRequest<Inquiry[]>((signal) => inquiryApi.list(signal), []);
  const [handled, setHandled] = useState<Record<string, Inquiry>>({});
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  useModeratorRedirect(error);
  const items = (data ?? []).map((item) => handled[item.id] ?? item);

  async function handle(id: string, status: "REVIEWED" | "REJECTED") {
    if (pending) return;
    setPending(true); setActionError(null);
    try { const saved = await inquiryApi.handle(id, status); setHandled((current) => ({ ...current, [id]: saved })); }
    catch { setActionError("처리하지 못했습니다. 새로고침한 뒤 다시 시도해 주세요."); }
    finally { setPending(false); }
  }

  return (
    <AdminPage title="문의·정정" note="회원이 보낸 것은 처리하면 회원에게 알림이 갑니다." error={actionError}>
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="문의를 불러오는 중..." error={error ? "문의를 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "받은 문의가 없습니다."}>
          <ul className="entry-list" aria-label="문의 목록">
            {items.map((item) => (
              <Entry key={item.id} title={item.title} state={<ReviewState status={item.status} />}
                meta={<><span>{item.kind === "INQUIRY" ? "문의" : "정정"}</span><time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>{item.memberId ? <span className="entry-id">{item.memberId}</span> : <span>비회원</span>}</>}
                actions={item.status === "OPEN" ? <><button className="button button-primary" type="button" disabled={pending} onClick={() => void handle(item.id, "REVIEWED")}>처리 완료</button><button className="button button-soft" type="button" disabled={pending} onClick={() => void handle(item.id, "REJECTED")}>반영 안 함</button></> : undefined}>{item.body}</Entry>
            ))}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
