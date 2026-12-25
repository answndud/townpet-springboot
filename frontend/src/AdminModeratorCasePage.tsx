import { useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { ApiError, apiFetch, apiMutate } from "./api/client";
import AdminPage, { ReviewState, actionLabel, targetLabel, useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import MemberActionForm from "./components/MemberActionForm";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type CaseItem = { id: string; caseType: string; targetType: string; targetId: string | null; subject: string; detail: string | null; status: string; createdAt: string; resolvedAt: string | null };
const labels: Record<string, string> = { "care-feedbacks": "돌봄 피드백", "hospital-review-flags": "병원 후기 검토 요청" };

export default function AdminModeratorCasePage({ initialQueue }: { initialQueue?: string }) {
  const { queue: routeQueue } = useParams();
  const queue = routeQueue ?? initialQueue ?? "care-feedbacks";
  const queuePath = encodeURIComponent(queue);
  const navigate = useNavigate();
  const { data: items, error: requestError, loading, retry } = useAbortableRequest<CaseItem[]>((signal) => apiFetch<CaseItem[]>(`/api/admin/${queuePath}`, { signal }), [queuePath]);
  const [pendingCaseId, setPendingCaseId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  useModeratorRedirect(requestError);

  const review = async (id: string, status: "REVIEWED" | "DISMISSED") => {
    if (pendingCaseId) return;
    setPendingCaseId(id);
    setActionError(null);
    setNotice(null);
    try {
      await apiMutate<CaseItem>(`/api/admin/${queuePath}/${encodeURIComponent(id)}`, { method: "PATCH", headers: { "content-type": "application/json" }, body: JSON.stringify({ status }) });
      setNotice(status === "REVIEWED" ? "검토 완료로 처리했습니다." : "기각했습니다.");
      retry();
    } catch (requestError) {
      if (requestError instanceof ApiError && [401, 403].includes(requestError.status)) navigate("/", { replace: true });
      else setActionError("상태를 바꾸지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setPendingCaseId(null);
    }
  };

  const cases = items ?? [];
  return (
    <AdminPage title={labels[queue] ?? "운영 검토 큐"} error={actionError} notice={notice}>
      <MemberActionForm onError={setActionError} onNotice={setNotice} />
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="검토할 내용을 불러오는 중..." error={requestError ? "검토할 내용을 불러오지 못했습니다." : null} onRetry={retry} empty={cases.length ? null : "대기 건 없음"}>
          <ul className="entry-list" aria-label="검토 목록">
            {cases.map((item) => (
              <Entry key={item.id} title={actionLabel(item.subject)} state={<ReviewState status={item.status} />}
                meta={<><span>{targetLabel(item.targetType)}</span><time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>{item.targetId ? <span className="entry-id">{item.targetId}</span> : null}</>}
                actions={item.status === "OPEN" ? <>
                  <button className="button button-primary" type="button" disabled={Boolean(pendingCaseId)} onClick={() => void review(item.id, "REVIEWED")}>{pendingCaseId === item.id ? "처리 중..." : "검토 완료"}</button>
                  <button className="button button-soft" type="button" disabled={Boolean(pendingCaseId)} onClick={() => void review(item.id, "DISMISSED")}>기각</button>
                </> : null}>
                {item.detail ?? "상세 설명 없음"}
              </Entry>
            ))}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
