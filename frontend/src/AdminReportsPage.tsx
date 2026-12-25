import { useState } from "react";
import { Link, useParams } from "react-router-dom";
import { adminModerationApi, ApiError, apiFetch } from "./api/client";
import AdminPage, { ReviewState, targetLabel, useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type Report = { id: string; targetType: string; targetId: string; reason: string; detail: string | null; status: string; createdAt: string };

const REASONS: Record<string, string> = { SPAM: "광고·도배", ABUSE: "욕설·괴롭힘", PRIVACY: "개인정보 노출", ILLEGAL: "불법 정보", OTHER: "기타" };

export default function AdminReportsPage() {
  const { reportId } = useParams();
  const { data, error: requestError, loading, retry } = useAbortableRequest<Report | Report[]>((signal) => apiFetch<Report | Report[]>(reportId ? `/api/admin/reports/${encodeURIComponent(reportId)}` : "/api/admin/reports", { signal }), [reportId]);
  const [pendingAction, setPendingAction] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const detail = reportId && data && !Array.isArray(data) ? data : null;
  const content = detail ? [detail] : Array.isArray(data) ? data : [];
  useModeratorRedirect(requestError);

  async function act(item: Report, status: "REVIEWED" | "REJECTED") {
    if (pendingAction) return;
    setPendingAction(`${item.id}:${status}`); setActionError(null); setNotice(null);
    try { await adminModerationApi.reviewReport(item.id, status); setNotice(status === "REVIEWED" ? "신고를 검토 완료 처리했습니다." : "신고를 기각했습니다."); retry(); }
    catch (requestError) { setActionError(requestError instanceof ApiError ? "신고 상태를 변경하지 못했습니다." : "처리 중 오류가 발생했습니다."); }
    finally { setPendingAction(null); }
  }
  async function hide(item: Report) {
    if (item.targetType !== "PUBLICATION" || pendingAction) return;
    setPendingAction(`${item.id}:hide`); setActionError(null); setNotice(null);
    try { await adminModerationApi.setPublicationVisibility(item.targetId, false, `신고 ${item.id} 검토 결과`); setNotice("게시글을 숨겼습니다."); }
    catch { setActionError("게시글을 숨기지 못했습니다."); }
    finally { setPendingAction(null); }
  }
  return (
    <AdminPage title={reportId ? "신고 상세" : "신고 큐"} back={reportId ? { label: "신고 큐", href: "/admin/reports" } : undefined} error={actionError} notice={notice}>
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="신고를 불러오는 중..." error={requestError ? "신고 정보를 불러오지 못했습니다." : null} onRetry={retry} empty={content.length ? null : "처리할 신고 없음"}>
          <ul className="entry-list" aria-label="신고 목록">
            {content.map((item) => {
              const title = `${targetLabel(item.targetType)} 신고: ${REASONS[item.reason] ?? item.reason}`;
              return (
                <Entry key={item.id} title={detail ? title : <Link to={`/admin/reports/${item.id}`}>{title}</Link>} state={<ReviewState status={item.status} />}
                  meta={<><time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>{item.targetType === "PUBLICATION" ? <Link to={`/posts/${item.targetId}`}>신고된 글 보기</Link> : <span className="entry-id">{item.targetId}</span>}</>}
                  actions={detail && item.status === "OPEN" ? <>
                    <button className="button button-primary" disabled={Boolean(pendingAction)} type="button" onClick={() => void act(item, "REVIEWED")}>{pendingAction === `${item.id}:REVIEWED` ? "처리 중..." : "검토 완료"}</button>
                    <button className="button button-soft" disabled={Boolean(pendingAction)} type="button" onClick={() => void act(item, "REJECTED")}>{pendingAction === `${item.id}:REJECTED` ? "처리 중..." : "기각"}</button>
                    {item.targetType === "PUBLICATION" ? <button className="button button-danger" disabled={Boolean(pendingAction)} type="button" onClick={() => void hide(item)}>{pendingAction === `${item.id}:hide` ? "처리 중..." : "게시글 숨김"}</button> : null}
                  </> : null}>
                  {item.detail ?? "상세 설명 없음"}
                </Entry>
              );
            })}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
