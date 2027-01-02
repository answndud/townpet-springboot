import { useState, type ReactNode } from "react";
import { Link, useParams } from "react-router-dom";
import { adminModerationApi } from "./api/admin";
import { apiFetch, type ContentKind } from "./api/client";
import AdminPage, { ReviewState, targetLabel, useModeratorRedirect, useSaveFailure } from "./components/AdminPage";
import GuestBlockButton from "./components/GuestBlockButton";
import { Entry, ListState, ListTabs } from "./components/BoardPage";
import { useLoadMore } from "./hooks/useLoadMore";
import { formatDateTime } from "./utils/date";
import { HIDE_REASONS } from "./utils/hideReason";

/** The list leaves out `openReports`, which only the page of one report shows. */
type Report = {
  id: string; targetType: string; targetId: string; reason: string; detail: string | null; status: string; createdAt: string; openReports?: number;
  target?: { title: string | null; excerpt: string; authorMemberId: string | null; authorNickname: string | null; path: string | null; visible: boolean } | null;
};
type Settled = "REVIEWED" | "REJECTED";
type Status = "OPEN" | Settled;
const TABS = [["OPEN", "처리 대기"], ["REVIEWED", "처리 완료"], ["REJECTED", "문제 없음"]] as const;

/** Where a moderator reads the reported post. The server says it for a sighting and a member. */
const TARGET_PATHS: Record<"PUBLICATION" | Exclude<ContentKind, "SIGHTING">, (id: string) => string> = {
  PUBLICATION: (id) => `/posts/${id}`, MARKETPLACE: (id) => `/marketplace/${id}`, ADOPTION: (id) => `/adoptions/${id}`, LOST_FOUND: (id) => `/lost-found/${id}`,
  GATHERING: (id) => `/gatherings/${id}`, CARE_REQUEST: (id) => `/care/${id}`, HOSPITAL_REVIEW: (id) => `/hospital-reviews/${id}`, VOLUNTEER: (id) => `/volunteer/${id}`,
};
const isPost = (type: string): type is keyof typeof TARGET_PATHS => type in TARGET_PATHS;
const canHide = (type: string) => isPost(type) || type === "COMMENT" || type === "SIGHTING";

const REASONS: Record<string, string> = { ...HIDE_REASONS, OTHER: "기타" };

export default function AdminReportsPage() {
  const { reportId } = useParams();
  const [status, setStatus] = useState<Status>("OPEN");
  // One report is a list of one.
  const { items: content, error: requestError, loading, retry, more } = useLoadMore<Report>(async (cursor, signal) => reportId
    ? { items: [await apiFetch<Report>(`/api/admin/reports/${encodeURIComponent(reportId)}`, { signal })], nextCursor: null }
    : apiFetch(`/api/admin/reports?status=${status}${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ""}`, { signal }), [reportId, status]);
  const [pendingAction, setPendingAction] = useState<string | null>(null);
  const [actionError, setActionError] = useState<ReactNode>(null);
  const saveFailure = useSaveFailure();
  const [notice, setNotice] = useState<string | null>(null);
  const detail = reportId ? content[0] ?? null : null;
  const [selected, setSelected] = useState<string[]>([]);
  // What the authors read; until something is typed it is what was reported.
  const [typedReason, setTypedReason] = useState<string | null>(null);
  useModeratorRedirect(requestError);

  function toggle(id: string) {
    setSelected((current) => current.includes(id) ? current.filter((other) => other !== id) : [...current, id]);
  }
  async function takeDown({ targetType, targetId, reason: reported, target }: Report) {
    const reason = typedReason?.trim() || HIDE_REASONS[reported] || HIDE_REASONS.OTHER;
    if (target?.visible === false) return;
    if (targetType === "COMMENT") await adminModerationApi.moderateComment(targetId, "DELETE", reason);
    else if (targetType === "PUBLICATION") await adminModerationApi.setPublicationVisibility(targetId, false, reason);
    else await adminModerationApi.setContentVisibility(targetType as ContentKind, targetId, false, reason);
  }
  /** Takes down what was reported first, so that nobody is told of something that did not happen. */
  async function settle(reports: Report[], status: Settled) {
    if (!reports.length || pendingAction) return;
    setPendingAction(status); setActionError(null); setNotice(null);
    const done: string[] = [];
    const handled = new Set<string>();
    let failure: unknown = null;
    try {
      for (const report of reports) {
        const target = `${report.targetType}:${report.targetId}`;
        try {
          if (status === "REVIEWED" && canHide(report.targetType) && !handled.has(target)) await takeDown(report);
          handled.add(target);
          done.push(report.id);
        } catch (requestError) { failure = requestError; }
      }
      // The server takes 100 at a time.
      for (let from = 0; from < done.length; from += 100) await adminModerationApi.reviewReports(done.slice(from, from + 100), status);
      if (done.length) setNotice(status === "REVIEWED" ? `신고 ${done.length}건을 처리했습니다. 신고한 회원에게 알립니다.` : `신고 ${done.length}건을 문제 없음으로 끝냈습니다.`);
    } catch (requestError) { failure = requestError; done.length = 0; }
    setSelected((current) => current.filter((id) => !done.includes(id)));
    if (failure) setActionError(saveFailure(failure, `신고 ${reports.length - done.length}건을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.`));
    setPendingAction(null);
    if (!failure) setTypedReason(null);
    retry();
  }
  function settleSelected(status: Settled) {
    const reports = content.filter((item) => selected.includes(item.id));
    if (status === "REVIEWED" && !window.confirm(`선택한 신고 ${reports.length}건의 글과 댓글을 숨기고 처리를 끝낼까요?`)) return;
    void settle(reports, status);
  }
  return (
    <AdminPage title={reportId ? "신고 상세" : "신고 처리"} back={reportId ? { label: "신고 처리", href: "/admin/reports" } : undefined} error={actionError} notice={notice}>
      {reportId ? null : <ListTabs label="신고 상태" tabs={TABS} value={status} onChange={(next) => { setStatus(next); setSelected([]); setTypedReason(null); setNotice(null); setActionError(null); }} />}
      <section className={reportId ? "ruled-list" : undefined} aria-busy={loading}>
        <ListState loading={loading} loadingText="신고를 불러오는 중..." error={requestError ? "신고 정보를 불러오지 못했습니다." : null} onRetry={retry} empty={content.length ? null : status === "OPEN" ? "처리할 신고가 없습니다." : "처리한 신고가 없습니다."}>
          {detail || status !== "OPEN" ? null : (
            <div className="bulk-actions">
              <label><input type="checkbox" checked={selected.length === content.length} onChange={(event) => setSelected(event.target.checked ? content.map((item) => item.id) : [])} />모두 선택 ({selected.length}/{content.length})</label>
              <input className="bulk-reason" aria-label="숨기는 사유" placeholder="사유 (비우면 신고 이유를 보냅니다)" maxLength={500} value={typedReason ?? ""} onChange={(event) => setTypedReason(event.target.value)} />
              <button className="button button-soft" type="button" aria-label="선택한 신고 숨기고 처리 완료" disabled={!selected.length || Boolean(pendingAction) || content.some((item) => selected.includes(item.id) && item.targetType === "MEMBER")} onClick={() => settleSelected("REVIEWED")}>{pendingAction === "REVIEWED" ? "처리 중..." : "숨기고 처리 완료"}</button>
              <button className="button button-soft" type="button" aria-label="선택한 신고 문제 없음" disabled={!selected.length || Boolean(pendingAction)} onClick={() => settleSelected("REJECTED")}>{pendingAction === "REJECTED" ? "처리 중..." : "문제 없음"}</button>
            </div>
          )}
          <ul className={detail ? "entry-list" : "entry-list compact-rows"} aria-label="신고 목록">
            {content.map((item) => {
              const title = `${targetLabel(item.targetType)} 신고: ${REASONS[item.reason] ?? item.reason}`;
              return (
                <Entry key={item.id} select={detail || status !== "OPEN" ? null : <input type="checkbox" aria-label={`${title} 신고 선택`} checked={selected.includes(item.id)} onChange={() => toggle(item.id)} />} title={detail ? title : <Link to={`/admin/reports/${item.id}`}>{title}</Link>} state={<ReviewState status={item.status} />}
                  meta={<><time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>{isPost(item.targetType) ? <Link to={TARGET_PATHS[item.targetType](item.targetId)}>신고된 글 보기</Link> : item.target?.path ? <Link to={item.target.path}>신고된 {targetLabel(item.targetType)} 보기</Link> : <span className="entry-id">{item.targetId}</span>}</>}
                  actions={detail && item.status === "OPEN" ? <>
                    {item.target && !item.target.authorMemberId && (item.targetType === "PUBLICATION" || item.targetType === "COMMENT") ? <GuestBlockButton kind={item.targetType} id={item.targetId} onResult={(next, failed) => { setNotice(next); setActionError(failed); }} /> : null}
                    <button className="button button-primary" disabled={Boolean(pendingAction)} type="button" onClick={() => void settle([item], "REVIEWED")}>{pendingAction === "REVIEWED" ? "처리 중..." : canHide(item.targetType) && item.target?.visible ? "숨기고 처리 완료" : "처리 완료"}</button>
                    <button className="button button-soft" disabled={Boolean(pendingAction)} type="button" onClick={() => void settle([item], "REJECTED")}>{pendingAction === "REJECTED" ? "처리 중..." : "문제 없음"}</button>
                  </> : null}
                  below={detail ? <><ReportedTarget report={detail} />{detail.status === "OPEN" && canHide(detail.targetType) && detail.target?.visible ? <label className="inquiry-reply">숨기는 사유 (작성자에게 보입니다)<input maxLength={500} value={typedReason ?? HIDE_REASONS[detail.reason] ?? HIDE_REASONS.OTHER} onChange={(event) => setTypedReason(event.target.value)} /></label> : null}</> : item.target ? <p className="entry-meta"><span>{[item.target.title, item.target.excerpt].filter(Boolean).join(": ").slice(0, 120)}</span>{item.target.visible ? null : <span>이미 숨김</span>}</p> : <p className="entry-meta">신고된 내용을 찾을 수 없습니다.</p>}>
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
        {targetType === "MEMBER" ? null : <span>{target.visible ? "공개 중" : "이미 숨김"}</span>}
        <span>처리 안 된 신고 {openReports}건</span>
      </p>
      {targetType === "MEMBER" ? <p className="field-help">경고나 정지는 회원 화면에서 먼저 한 뒤 처리 완료를 눌러 주세요.</p> : null}
    </section>
  );
}
