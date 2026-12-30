import { useState } from "react";
import { Link } from "react-router-dom";
import { adminModerationApi, ApiError } from "./api/client";
import AdminPage from "./components/AdminPage";
import { SectionHeading } from "./components/PostRows";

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
      <nav className="admin-menu" aria-label="운영 기능">
        <section><h2>신고·검토</h2><Link to="/admin/reports">신고 큐</Link><Link to="/admin/hidden-posts">숨긴 글</Link><Link to="/admin/comments">댓글 운영 관리</Link><Link to="/admin/corrections">정보 정정</Link><Link to="/admin/hospital-review-flags">병원 후기 검토</Link><Link to="/admin/care-feedbacks">돌봄 피드백</Link><Link to="/admin/moderation/direct">회원 조치</Link></section>
        <section><h2>기록·보안</h2><Link to="/admin/moderation-logs">운영 로그</Link><Link to="/admin/auth-audits">인증 감사</Link><Link to="/admin/mfa">운영자 인증</Link></section>
        <section><h2>서비스 관리</h2><Link to="/admin/notices">공지</Link><Link to="/admin/breeds">품종 카탈로그</Link><Link to="/admin/personalization">개인화 설정</Link><Link to="/admin/posting-rules">글쓰기 제한</Link><Link to="/admin/policies">정책 문서</Link></section>
      </nav>
      <section>
        <SectionHeading title="미디어 업로드 정리" />
        <p className="section-note">글에 붙지 않은 채 기한이 지난 업로드 파일을 지웁니다.</p>
        <div className="post-actions post-actions-start">
          <button className="button button-soft" disabled={Boolean(pending)} type="button" onClick={() => void cleanup(true)}>{pending === "inspect" ? "점검 중..." : "만료 업로드 점검"}</button>
          <button className="button button-danger" disabled={Boolean(pending)} type="button" onClick={() => void cleanup(false)}>{pending === "cleanup" ? "삭제 중..." : "만료 업로드 삭제"}</button>
        </div>
      </section>
    </AdminPage>
  );
}
