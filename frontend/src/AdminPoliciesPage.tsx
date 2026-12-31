import { useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { adminPolicyApi, ApiError, type PolicyDraft } from "./api/client";
import AdminPage from "./components/AdminPage";
import { ListState, ListTabs } from "./components/BoardPage";
import { BoardForm } from "./components/FormPage";
import PolicyText from "./components/PolicyText";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

export default function AdminPoliciesPage() {
  const [key, setKey] = useState("TERMS");
  const { data: item, error: requestError, loading, retry } = useAbortableRequest<PolicyDraft>((signal) => adminPolicyApi.get(key, signal), [key]);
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

  const edited = Boolean(item) && (title.trim() !== item?.title || body.trim() !== item?.body);
  const openValues = [...new Set(body.match(/\[확인 필요[^\]]*\]?/g) ?? [])];

  async function run(work: () => Promise<unknown>, done: string, failed: string) {
    if (pending) return;
    setPending(true); setActionError(null); setNotice(null);
    try { await work(); setNotice(done); retry(); }
    catch (requestError) { setActionError(requestError instanceof ApiError && requestError.problem.code === "POLICY_NOT_READY" ? "[확인 필요]로 적힌 값을 모두 채운 뒤에 공개할 수 있습니다." : failed); }
    finally { setPending(false); }
  }

  function save(event: FormEvent) {
    event.preventDefault();
    void run(() => adminPolicyApi.update({ key, title: title.trim(), body: body.trim() }), "초안을 저장했습니다. 아직 공개되지 않았습니다.", "초안을 저장하지 못했습니다.");
  }

  function publish() {
    if (window.confirm("저장한 초안을 모든 방문자에게 공개할까요?")) void run(() => adminPolicyApi.publish(key), "공개했습니다.", "공개하지 못했습니다.");
  }

  return (
    <AdminPage title="정책 관리" note="초안을 저장한 뒤 공개해야 방문자에게 보입니다." notice={notice}>
      <ListTabs label="정책 종류" tabs={[["TERMS", "이용약관"], ["PRIVACY", "개인정보 처리방침"], ["RULES", "운영 원칙"]]} value={key} onChange={(next) => { if (next === key) return; setKey(next); setTitle(""); setBody(""); setNotice(null); setActionError(null); }}>
        {item ? <span className="toolbar-note">{item.published ? "공개한 내용과 같음" : "공개하지 않은 초안"}, 저장 {formatDateTime(item.updatedAt)}</span> : null}
      </ListTabs>
      <ListState loading={loading} loadingText="정책을 불러오는 중..." error={requestError ? "정책을 불러오지 못했습니다." : null} onRetry={retry}>
        <BoardForm onSubmit={save} error={actionError} submitLabel="초안 저장" pendingLabel="저장 중..." pending={pending}>
          <label>제목<input required value={title} onChange={(e) => setTitle(e.target.value)} /></label>
          <label>본문<textarea required rows={20} maxLength={20000} value={body} onChange={(e) => setBody(e.target.value)} /></label>
          <p className="field-help">"## "로 시작하는 줄은 제목, "- "로 시작하는 줄은 목록이 됩니다. 제목과 문단 사이에는 빈 줄을 넣어 주세요.</p>
        </BoardForm>
        {openValues.length ? <div className="field-help"><p>공개하기 전에 채울 값:</p><ul>{openValues.map((value) => <li key={value}>{value}</li>)}</ul></div> : null}
        <div className="post-actions post-actions-start">
          <button className="button button-primary" type="button" disabled={pending || edited || !item || item.published || openValues.length > 0} onClick={publish}>공개하기</button>
          <Link className="button button-soft" to={`/${key.toLowerCase()}`} target="_blank">공개된 화면 보기</Link>
        </div>
        {edited ? <p className="field-help">고친 내용을 저장한 뒤에 공개할 수 있습니다.</p> : null}
        <details><summary>미리 보기</summary><PolicyText body={body} /></details>
      </ListState>
    </AdminPage>
  );
}
