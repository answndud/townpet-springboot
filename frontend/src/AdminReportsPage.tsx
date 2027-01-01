import { useState } from "react";
import { Link, useParams } from "react-router-dom";
import { adminModerationApi, ApiError, apiFetch, type ContentKind } from "./api/client";
import AdminPage, { ReviewState, targetLabel, useModeratorRedirect } from "./components/AdminPage";
import GuestBlockButton from "./components/GuestBlockButton";
import { Entry, ListState, ListTabs } from "./components/BoardPage";
import { useLoadMore } from "./hooks/useLoadMore";
import { formatDateTime } from "./utils/date";

/** The list leaves out the last two, which only the page of one report shows. */
type Report = {
  id: string; targetType: string; targetId: string; reason: string; detail: string | null; status: string; createdAt: string; openReports?: number;
  target?: { title: string | null; excerpt: string; authorMemberId: string | null; authorNickname: string | null; path: string | null; visible: boolean } | null;
};
type Status = "OPEN" | "REVIEWED" | "REJECTED";
const TABS = [["OPEN", "처리 대기"], ["REVIEWED", "검토 완료"], ["REJECTED", "기각"]] as const;

/** Where a moderator reads the reported post. The server says it for a sighting and a member. */
const TARGET_PATHS: Record<"PUBLICATION" | Exclude<ContentKind, "SIGHTING">, (id: string) => string> = {
  PUBLICATION: (id) => `/posts/${id}`, MARKETPLACE: (id) => `/marketplace/${id}`, ADOPTION: (id) => `/adoptions/${id}`, LOST_FOUND: (id) => `/lost-found/${id}`,
  GATHERING: (id) => `/gatherings/${id}`, CARE_REQUEST: (id) => `/care/${id}`, HOSPITAL_REVIEW: (id) => `/hospital-reviews/${id}`, VOLUNTEER: (id) => `/volunteer/${id}`,
};
const isPost = (type: string): type is keyof typeof TARGET_PATHS => type in TARGET_PATHS;
const canHide = (type: string) => isPost(type) || type === "COMMENT" || type === "SIGHTING";

const REASONS: Record<string, string> = { SPAM: "광고·도배", ABUSE: "욕설·괴롭힘", PRIVACY: "개인정보 노출", ILLEGAL: "불법 정보", OTHER: "기타" };

export default function AdminReportsPage() {
  const { reportId } = useParams();
  const [status, setStatus] = useState<Status>("OPEN");
  // One report is a list of one.
  const { items: content, error: requestError, loading, retry, more } = useLoadMore<Report>(async (cursor, signal) => reportId
    ? { items: [await apiFetch<Report>(`/api/admin/reports/${encodeURIComponent(reportId)}`, { signal })], nextCursor: null }
    : apiFetch(`/api/admin/reports?status=${status}${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ""}`, { signal }), [reportId, status]);
  const [pendingAction, setPendingAction] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const detail = reportId ? content[0] ?? null : null;
  const [selected, setSelected] = useState<string[]>([]);
  useModeratorRedirect(requestError);

  function toggle(id: string) {
    setSelected((current) => current.includes(id) ? current.filter((other) => other !== id) : [...current, id]);
  }
  async function reviewSelected(status: "REVIEWED" | "REJECTED") {
    if (!selected.length || pendingAction) return;
    setPendingAction(`bulk:${status}`); setActionError(null); setNotice(null);
    try {
      let updated = 0;
      // The server takes 100 at a time.
      for (let from = 0; from < selected.length; from += 100) updated += (await adminModerationApi.reviewReports(selected.slice(from, from + 100), status)).updated;
      setNotice(status === "REVIEWED" ? `신고 ${updated}건을 검토 완료 처리했습니다.` : `신고 ${updated}건을 기각했습니다.`);
      setSelected([]);
      retry();
    } catch { setActionError("선택한 신고를 처리하지 못했습니다."); }
    finally { setPendingAction(null); }
  }

  async function act(item: Report, status: "REVIEWED" | "REJECTED") {
    if (pendingAction) return;
    setPendingAction(`${item.id}:${status}`); setActionError(null); setNotice(null);
    try { await adminModerationApi.reviewReport(item.id, status); setNotice(status === "REVIEWED" ? "신고를 검토 완료 처리했습니다." : "신고를 기각했습니다."); retry(); }
    catch (requestError) { setActionError(requestError instanceof ApiError ? "신고 상태를 변경하지 못했습니다." : "처리 중 오류가 발생했습니다."); }
    finally { setPendingAction(null); }
  }
  async function hide(item: Report) {
    if (pendingAction) return;
    const reason = `신고 ${item.id} 검토 결과`;
    setPendingAction(`${item.id}:hide`); setActionError(null); setNotice(null);
    try {
      if (item.targetType === "COMMENT") await adminModerationApi.moderateComment(item.targetId, "DELETE", reason);
      else if (item.targetType === "PUBLICATION") await adminModerationApi.setPublicationVisibility(item.targetId, false, reason);
      else if (canHide(item.targetType)) await adminModerationApi.setContentVisibility(item.targetType as ContentKind, item.targetId, false, reason);
      setNotice(item.targetType === "COMMENT" ? "댓글을 삭제했습니다." : "게시글을 숨겼습니다."); retry(); }
    catch { setActionError(item.targetType === "COMMENT" ? "댓글을 삭제하지 못했습니다." : "게시글을 숨기지 못했습니다."); }
    finally { setPendingAction(null); }
  }
  return (
    <AdminPage title={reportId ? "신고 상세" : "신고 큐"} back={reportId ? { label: "신고 큐", href: "/admin/reports" } : undefined} error={actionError} notice={notice}>
      {reportId ? null : <ListTabs label="신고 상태" tabs={TABS} value={status} onChange={(next) => { setStatus(next); setSelected([]); setNotice(null); setActionError(null); }} />}
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="신고를 불러오는 중..." error={requestError ? "신고 정보를 불러오지 못했습니다." : null} onRetry={retry} empty={content.length ? null : status === "OPEN" ? "처리할 신고 없음" : "처리한 신고 없음"}>
          {detail || status !== "OPEN" ? null : (
            <div className="bulk-actions">
              <label><input type="checkbox" checked={selected.length === content.length} onChange={(event) => setSelected(event.target.checked ? content.map((item) => item.id) : [])} />모두 선택 ({selected.length}/{content.length})</label>
              <button className="button button-soft" type="button" aria-label="선택한 신고 검토 완료" disabled={!selected.length || Boolean(pendingAction)} onClick={() => void reviewSelected("REVIEWED")}>{pendingAction === "bulk:REVIEWED" ? "처리 중..." : "검토 완료"}</button>
              <button className="button button-soft" type="button" aria-label="선택한 신고 기각" disabled={!selected.length || Boolean(pendingAction)} onClick={() => void reviewSelected("REJECTED")}>{pendingAction === "bulk:REJECTED" ? "처리 중..." : "기각"}</button>
            </div>
          )}
          <ul className="entry-list" aria-label="신고 목록">
            {content.map((item) => {
              const title = `${targetLabel(item.targetType)} 신고: ${REASONS[item.reason] ?? item.reason}`;
              return (
                <Entry key={item.id} select={detail || status !== "OPEN" ? null : <input type="checkbox" aria-label={`${title} 신고 선택`} checked={selected.includes(item.id)} onChange={() => toggle(item.id)} />} title={detail ? title : <Link to={`/admin/reports/${item.id}`}>{title}</Link>} state={<ReviewState status={item.status} />}
                  meta={<><time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>{isPost(item.targetType) ? <Link to={TARGET_PATHS[item.targetType](item.targetId)}>신고된 글 보기</Link> : item.target?.path ? <Link to={item.target.path}>신고된 {targetLabel(item.targetType)} 보기</Link> : <span className="entry-id">{item.targetId}</span>}</>}
                  actions={detail && item.status === "OPEN" ? <>
                    {item.target && !item.target.authorMemberId && (item.targetType === "PUBLICATION" || item.targetType === "COMMENT") ? <GuestBlockButton kind={item.targetType} id={item.targetId} onResult={(next, failed) => { setNotice(next); setActionError(failed); }} /> : null}
                    <button className="button button-primary" disabled={Boolean(pendingAction)} type="button" onClick={() => void act(item, "REVIEWED")}>{pendingAction === `${item.id}:REVIEWED` ? "처리 중..." : "검토 완료"}</button>
                    <button className="button button-soft" disabled={Boolean(pendingAction)} type="button" onClick={() => void act(item, "REJECTED")}>{pendingAction === `${item.id}:REJECTED` ? "처리 중..." : "기각"}</button>
                    {canHide(item.targetType) && item.target?.visible !== false ? <button className="button button-danger" disabled={Boolean(pendingAction)} type="button" onClick={() => void hide(item)}>{pendingAction === `${item.id}:hide` ? "처리 중..." : item.targetType === "COMMENT" ? "댓글 삭제" : "게시글 숨김"}</button> : null}
                  </> : null}
                  below={detail ? <ReportedTarget report={detail} /> : null}>
                  {item.detail ?? "상세 설명 없음"}
                </Entry>
              );
            })}
          </ul>
          {more}
        </ListState>
      </section>
    </AdminPage>
  );
}

function ReportedTarget({ report: { target, targetType, openReports } }: { report: Report }) {
  if (!target) return <p className="entry-meta">신고된 내용을 찾을 수 없습니다.</p>;
  return (
    <section className="form-box" aria-label="신고된 내용">
      {target.title ? <h3>{target.title}</h3> : null}
      <p className="entry-body">{target.excerpt}</p>
      <p className="entry-meta">
        <span>{targetType === "MEMBER" ? "회원" : "작성자"} {target.authorMemberId ? <Link to={`/admin/members/${target.authorMemberId}`}>{target.authorNickname ?? "회원"}</Link> : "비회원"}</span>
        {targetType === "MEMBER" ? null : <span>{target.visible ? "공개 중" : "이미 내려감"}</span>}
        <span>처리 안 된 신고 {openReports}건</span>
      </p>
    </section>
  );
}
