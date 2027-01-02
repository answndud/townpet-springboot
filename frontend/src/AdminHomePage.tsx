import { useState } from "react";
import { Link } from "react-router-dom";
import { adminModerationApi, dashboardApi } from "./api/admin";
import { ApiError, type Dashboard } from "./api/client";
import AdminPage, { useModeratorRedirect } from "./components/AdminPage";
import { DataRows, FactList, ListState } from "./components/BoardPage";
import { SectionHeading } from "./components/PostRows";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

/** What the mail provider sends for us in a day. */
const MAIL_LIMIT = 100;
/** A backup runs every night, so a day and a half means that one did not. */
const BACKUP_LATE_MS = 36 * 60 * 60 * 1000;

function ServerState({ server }: { server: Dashboard["server"] }) {
  const gigabytes = (bytes: number) => `${Math.floor(bytes / 1024 ** 3)}GB`;
  const backupLate = server.lastBackupAt !== null && Date.now() - Date.parse(server.lastBackupAt) > BACKUP_LATE_MS;
  return <>
    <SectionHeading title="서버 상태" />
    {server.freeBytes < server.totalBytes * 0.15 ? <p className="form-error section-note" role="alert">서버의 디스크 공간이 얼마 남지 않았습니다. 가득 차면 글과 사진을 저장할 수 없습니다.</p> : null}
    {backupLate ? <p className="form-error section-note" role="alert">하루 반 넘게 백업이 되지 않았습니다. 서버의 백업 기록을 확인해 주세요.</p> : null}
    {server.lateNotifications ? <p className="form-error section-note" role="alert">10분 넘게 보내지 못한 알림이 있습니다. 메일 발송 서비스의 상태를 확인해 주세요.</p> : null}
    <FactList facts={[
      ["디스크 공간", `${gigabytes(server.freeBytes)} 남음 · 전체 ${gigabytes(server.totalBytes)}`],
      ["마지막 백업", server.lastBackupAt ? formatDateTime(server.lastBackupAt) : "아직 기록이 없습니다"],
      ["밀린 알림", `${server.lateNotifications}건`],
    ]} />
  </>;
}

function DashboardNumbers() {
  const { data, error, loading, retry } = useAbortableRequest<Dashboard>((signal) => dashboardApi.get(signal), []);
  useModeratorRedirect(error);
  return (
    <section aria-label="운영 현황" aria-busy={loading}>
      <SectionHeading title="운영 현황" />
      <ListState loading={loading} loadingText="현황을 불러오는 중..." error={error ? "현황을 불러오지 못했습니다." : null} onRetry={retry}>
        {data ? <>
          {data.mailsLastDay >= MAIL_LIMIT * 0.8 ? <p className="form-error section-note" role="alert">하루 메일 한도 {MAIL_LIMIT}통에 가까워졌습니다. 한도를 넘으면 가입 인증과 비밀번호 재설정 메일도 나가지 않습니다.</p> : null}
          {data.failedMailsLastDay ? <p className="form-error section-note" role="alert">최근 24시간 동안 메일 {data.failedMailsLastDay}통을 보내지 못했습니다. 메일 발송 서비스의 상태와 한도를 확인해 주세요.</p> : null}
          <FactList facts={[
            ["대기 중인 신고", <Link to="/admin/reports">{data.openReports}건</Link>],
            ["대기 중인 문의", <Link to="/admin/corrections">{data.openInquiries}건</Link>],
            ["새 가입자", `오늘 ${data.membersToday}명 · 최근 7일 ${data.membersThisWeek}명`],
            ["새 글", `오늘 ${data.postsToday}개 · 최근 7일 ${data.postsThisWeek}개`],
            ["보낸 메일", `최근 24시간 ${data.mailsLastDay}통 · 하루 한도 ${MAIL_LIMIT}통`],
          ]} />
          <ServerState server={data.server} />
          <Usages title="많이 찾은 검색어" note="최근 7일 동안 두 번 이상 찾은 단어입니다. 전화번호처럼 보이는 검색은 남기지 않습니다." items={data.searches} empty="아직 모인 검색어가 없습니다." />
          <Usages title="유입 경로" note="최근 7일 동안 어느 사이트에서 들어왔는지입니다." items={data.referrers} empty="아직 모인 방문 기록이 없습니다." />
        </> : null}
      </ListState>
    </section>
  );
}

function Usages({ title, note, items, empty }: { title: string; note: string; items: Dashboard["searches"]; empty: string }) {
  return <>
    <SectionHeading title={title} />
    <p className="section-note">{note}</p>
    {items.length ? <DataRows label={title} title="이름" columns={[{ label: "횟수", width: "72px", number: true }]} rows={items.map((item) => ({ key: item.label, title: item.label || "직접 방문", cells: [item.count] }))} /> : <p className="list-state">{empty}</p>}
  </>;
}

export default function AdminHomePage() {
  const [result, setResult] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [pending, setPending] = useState<"inspect" | "cleanup" | null>(null);

  async function cleanup(dryRun: boolean) {
    if (pending) return;
    setPending(dryRun ? "inspect" : "cleanup"); setError(null); setResult(null);
    try {
      const report = await adminModerationApi.mediaCleanup(dryRun);
      const size = `${(report.candidateBytes / 1024 / 1024).toFixed(1)}MB`;
      setResult(dryRun ? `만료된 파일이 ${report.candidateCount}개(${size}) 있습니다.` : `만료된 파일 ${report.candidateCount}개 중 ${report.deletedCount}개를 삭제했습니다.`);
    } catch (e) {
      setError(e instanceof ApiError && [401, 403].includes(e.status) ? "운영자 권한이 필요합니다." : "업로드 정리를 실행하지 못했습니다.");
    } finally { setPending(null); }
  }

  return (
    <AdminPage title="운영 콘솔" back={null} error={error} notice={result}>
      <DashboardNumbers />
      <nav className="admin-menu" aria-label="운영 기능">
        <section><h2>신고·검토</h2><Link to="/admin/recent">새 글·댓글</Link><Link to="/admin/reports">신고 처리</Link><Link to="/admin/hidden-posts">숨긴 글</Link><Link to="/admin/comments">댓글 관리</Link><Link to="/admin/corrections">문의·정정</Link><Link to="/admin/members">회원 찾기</Link></section>
        <section><h2>기록·보안</h2><Link to="/admin/moderation-logs">운영 로그</Link><Link to="/admin/auth-audits">인증 감사</Link><Link to="/admin/client-errors">화면 오류</Link><Link to="/admin/mfa">운영자 인증</Link><Link to="/admin/password">비밀번호 변경</Link></section>
        <section><h2>서비스 관리</h2><Link to="/admin/notices">공지</Link><Link to="/admin/guides">가이드</Link><Link to="/admin/neighborhoods">동네</Link><Link to="/admin/breeds">품종 카탈로그</Link><Link to="/admin/personalization">인기글 설정</Link><Link to="/admin/posting-rules">글쓰기 제한</Link><Link to="/admin/policies">정책 문서</Link></section>
      </nav>
      <section>
        <SectionHeading title="미디어 업로드 정리" />
        <p className="section-note">글에 붙지 않은 업로드 파일은 하루쯤 지나면 자동으로 지워집니다. 바로 지우고 싶을 때만 쓰세요.</p>
        <div className="post-actions post-actions-start">
          <button className="button button-soft" disabled={Boolean(pending)} type="button" onClick={() => void cleanup(true)}>{pending === "inspect" ? "점검 중..." : "만료 업로드 점검"}</button>
          <button className="button button-danger" disabled={Boolean(pending)} type="button" onClick={() => void cleanup(false)}>{pending === "cleanup" ? "삭제 중..." : "만료 업로드 삭제"}</button>
        </div>
      </section>
    </AdminPage>
  );
}
