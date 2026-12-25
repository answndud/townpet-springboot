import { useEffect, useState, type FormEvent } from "react";
import { adminPolicyApi, ApiError, type PolicyDocument } from "./api/client";
import AdminPage from "./components/AdminPage";
import { ListState, ListTabs } from "./components/BoardPage";
import { BoardForm } from "./components/FormPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

export default function AdminPoliciesPage() {
  const [key, setKey] = useState("TERMS");
  const { data: item, error: requestError, loading, retry } = useAbortableRequest<PolicyDocument>((signal) => adminPolicyApi.get(key, signal), [key]);
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    if (item) {
      setTitle(item.title);
      setBody(item.body);
    }
  }, [item]);

  async function save(event: FormEvent) {
    event.preventDefault();
    if (pending) return;
    setPending(true); setActionError(null); setNotice(null);
    try { await adminPolicyApi.update({ key, title: title.trim(), body: body.trim() }); setNotice("정책을 저장했습니다."); retry(); }
    catch (requestError) { setActionError(requestError instanceof ApiError ? "정책을 저장하지 못했습니다." : "오류가 발생했습니다."); }
    finally { setPending(false); }
  }

  return (
    <AdminPage title="정책 관리" notice={notice}>
      <ListTabs label="정책 종류" tabs={[["TERMS", "이용약관"], ["PRIVACY", "개인정보 처리방침"]]} value={key} onChange={(next) => { if (next === key) return; setKey(next); setTitle(""); setBody(""); setNotice(null); setActionError(null); }}>
        {item ? <span className="toolbar-note">최종 수정 {formatDateTime(item.updatedAt)}</span> : null}
      </ListTabs>
      <ListState loading={loading} loadingText="정책을 불러오는 중..." error={requestError ? "정책을 불러오지 못했습니다." : null} onRetry={retry}>
        <BoardForm onSubmit={save} error={actionError} submitLabel="저장" pendingLabel="저장 중..." pending={pending}>
          <label>제목<input required value={title} onChange={(e) => setTitle(e.target.value)} /></label>
          <label>본문<textarea required rows={16} value={body} onChange={(e) => setBody(e.target.value)} /></label>
        </BoardForm>
      </ListState>
    </AdminPage>
  );
}
