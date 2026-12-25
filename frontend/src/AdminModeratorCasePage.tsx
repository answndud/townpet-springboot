import { useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { adminModerationApi, ApiError, apiFetch, apiMutate } from "./api/client";
import AdminPage, { ReviewState, actionLabel, targetLabel, useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type CaseItem = { id: string; caseType: string; targetType: string; targetId: string | null; subject: string; detail: string | null; status: string; createdAt: string; resolvedAt: string | null };
const labels: Record<string, string> = { "care-feedbacks": "돌봄 피드백", "hospital-review-flags": "병원 후기 검토 요청", "moderation/direct": "직접 운영 검토" };

export default function AdminModeratorCasePage({ initialQueue }: { initialQueue?: string }) {
  const { queue: routeQueue } = useParams();
  const queue = routeQueue ?? initialQueue ?? "care-feedbacks";
  const queuePath = queue === "moderation/direct" ? queue : encodeURIComponent(queue);
  const navigate = useNavigate();
  const { data: items, error: requestError, loading, retry } = useAbortableRequest<CaseItem[]>((signal) => apiFetch<CaseItem[]>(`/api/admin/${queuePath}`, { signal }), [queuePath]);
  const [memberId, setMemberId] = useState("");
  const [reason, setReason] = useState("");
  const [pendingCaseId, setPendingCaseId] = useState<string | null>(null);
  const [pendingMemberAction, setPendingMemberAction] = useState<string | null>(null);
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

  const memberAction = async (action: "sanction" | "hide-content" | "restore-content") => {
    if (!memberId.trim() || pendingMemberAction) return;
    setPendingMemberAction(action);
    setActionError(null);
    setNotice(null);
    try {
      await adminModerationApi.memberAction(action, memberId.trim(), reason.trim() || "운영자 판단");
      setNotice("회원 운영 조치를 완료했습니다.");
    } catch (requestError) {
      setActionError(requestError instanceof ApiError && requestError.status === 404 ? "회원을 찾을 수 없습니다." : "회원 조치를 처리하지 못했습니다.");
    } finally {
      setPendingMemberAction(null);
    }
  };

  const cases = items ?? [];
  const actionDisabled = !memberId.trim() || Boolean(pendingMemberAction);
  return (
    <AdminPage title={labels[queue] ?? "운영 검토 큐"} error={actionError} notice={notice}>
      <section className="form-box">
        <h2>회원 운영 조치</h2>
        <div className="board-form">
          <div className="field-pair">
            <label>회원 ID<input value={memberId} onChange={(e) => setMemberId(e.target.value)} /></label>
            <label>사유<input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={500} /></label>
          </div>
          <div className="post-actions post-actions-start">
            <button className="button button-danger" type="button" disabled={actionDisabled} onClick={() => void memberAction("sanction")}>{pendingMemberAction === "sanction" ? "처리 중..." : "계정 제재"}</button>
            <button className="button button-soft" type="button" disabled={actionDisabled} onClick={() => void memberAction("hide-content")}>{pendingMemberAction === "hide-content" ? "처리 중..." : "콘텐츠 숨김"}</button>
            <button className="button button-soft" type="button" disabled={actionDisabled} onClick={() => void memberAction("restore-content")}>{pendingMemberAction === "restore-content" ? "처리 중..." : "콘텐츠 복구"}</button>
          </div>
        </div>
      </section>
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
