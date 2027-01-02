import { apiFetch } from "./api/client";
import AdminPage, { useModeratorRedirect } from "./components/AdminPage";
import { DataRows, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type AuthAudit = { memberId: string | null; nickname: string | null; moderator: boolean; action: string; createdAt: string; times: number };
const ACTIONS: Record<string, string> = {
  PASSWORD_RESET: "비밀번호 재설정", PASSWORD_CHANGED: "비밀번호 변경", EMAIL_VERIFIED: "이메일 인증", MFA_ENROLLMENT_STARTED: "추가 인증 등록 시작", MFA_ENROLLED: "추가 인증 등록", MFA_VERIFIED: "추가 인증 확인", MFA_RECOVERY_USED: "복구 코드 사용",
  LOGIN_FAILED: "비밀번호 틀림", MFA_FAILED: "추가 인증 실패", MFA_RECOVERY_FAILED: "복구 코드 틀림",
};

export default function AdminAuthAuditsPage() {
  const { data, error, loading, retry } = useAbortableRequest<AuthAudit[]>((signal) => apiFetch<AuthAudit[]>("/api/admin/auth-audits", { signal }), []);
  useModeratorRedirect(error);
  const items = data ?? [];
  return (
    <AdminPage title="인증 감사 기록" note="내가 하지 않은 추가 인증 실패가 있으면 비밀번호가 새어 나간 것이니 바로 바꾸세요." action={<a className="button button-soft" href="/api/admin/auth-audits/export">CSV 내보내기</a>}>
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="기록을 불러오는 중..." error={error ? "인증 감사 기록을 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "기록 없음"}>
          <DataRows label="인증 감사 목록" lead={{ label: "종류", width: "150px" }} title="회원" columns={[{ label: "횟수", width: "90px", number: true }, { label: "시각", width: "170px" }]}
            rows={items.map((item) => ({ key: `${item.memberId}-${item.createdAt}-${item.action}`, lead: ACTIONS[item.action] ?? item.action, title: `${item.nickname ?? "알 수 없는 회원"}${item.moderator ? " (운영자)" : ""}`, href: item.memberId ? `/admin/members/${item.memberId}` : undefined, cells: [item.times >= 100 ? "100번 이상" : `${item.times}번`, <time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>] }))} />
        </ListState>
      </section>
    </AdminPage>
  );
}
