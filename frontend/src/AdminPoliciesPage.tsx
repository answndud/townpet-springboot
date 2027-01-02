import { TextArea } from "./components/Fields";
import { useState, type FormEvent, type ReactNode } from "react";
import { Link } from "react-router-dom";
import { adminPolicyApi } from "./api/admin";
import { ApiError, type PolicyDraft } from "./api/client";
import AdminPage, { useModeratorRedirect, useSaveFailure } from "./components/AdminPage";
import { ListState, ListTabs } from "./components/BoardPage";
import { BoardForm } from "./components/FormPage";
import PolicyText from "./components/PolicyText";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { useDraft } from "./hooks/useDraft";
import { formatDateTime } from "./utils/date";

export default function AdminPoliciesPage() {
  const [key, setKey] = useState("TERMS");
  const { data: item, error: requestError, loading, retry } = useAbortableRequest<PolicyDraft>((signal) => adminPolicyApi.get(key, signal), [key]);
  useModeratorRedirect(requestError);
  // Empty until something is typed; then it holds both, so that the text outlives an ended sign-in.
  const [typed, setTyped] = useDraft(`admin-policy:${key}`, { title: "", body: "" });
  const { title, body } = typed.title || typed.body ? typed : { title: item?.title ?? "", body: item?.body ?? "" };
  const discard = () => setTyped({ title: "", body: "" });
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState<ReactNode>(null);
  const saveFailure = useSaveFailure();
  const [notice, setNotice] = useState<string | null>(null);

  const edited = Boolean(item) && (title.trim() !== item?.title || body.trim() !== item?.body);
  const openValues = [...new Set(body.match(/\[확인 필요[^\]]*\]?/g) ?? [])];

  async function run(work: () => Promise<unknown>, done: string, failed: string) {
    if (pending) return false;
    setPending(true); setActionError(null); setNotice(null);
    try { await work(); setNotice(done); retry(); return true; }
    catch (requestError) { setActionError(requestError instanceof ApiError && requestError.problem.code === "POLICY_NOT_READY" ? "[확인 필요]로 적힌 값을 모두 채운 뒤에 공개할 수 있습니다." : saveFailure(requestError, failed)); return false; }
    finally { setPending(false); }
  }

  async function save(event: FormEvent) {
    event.preventDefault();
    if (await run(() => adminPolicyApi.update({ key, title: title.trim(), body: body.trim() }), "초안을 저장했습니다. 아직 공개되지 않았습니다.", "초안을 저장하지 못했습니다.")) discard();
  }

  function publish() {
    if (window.confirm("저장한 초안을 모든 방문자에게 공개할까요?")) void run(() => adminPolicyApi.publish(key), "공개했습니다.", "공개하지 못했습니다.");
  }

  return (
    <AdminPage title="정책 관리" note="초안을 저장한 뒤 공개해야 방문자에게 보입니다." notice={notice}>
      <ListTabs label="정책 종류" tabs={[["TERMS", "이용약관"], ["PRIVACY", "개인정보 처리방침"], ["RULES", "운영 원칙"]]} value={key} onChange={(next) => { if (next === key) return; setKey(next); setNotice(null); setActionError(null); }}>
        {item ? <span className="toolbar-note">{item.published ? "공개한 내용과 같음" : "공개하지 않은 초안"}, 저장 {formatDateTime(item.updatedAt)}</span> : null}
      </ListTabs>
      <ListState loading={loading} loadingText="정책을 불러오는 중..." error={requestError ? "정책을 불러오지 못했습니다." : null} onRetry={retry}>
        <BoardForm onSubmit={save} error={actionError} submitLabel="초안 저장" pendingLabel="저장 중..." pending={pending}>
          <label>제목<input required value={title} onChange={(e) => setTyped({ title: e.target.value, body })} /></label>
          <label>본문<TextArea required rows={20} maxLength={20000} value={body} onChange={(e) => setTyped({ title, body: e.target.value })} /></label>
          <p className="field-help">"## "로 시작하는 줄은 제목, "- "로 시작하는 줄은 목록이 됩니다. 제목과 문단 사이에는 빈 줄을 넣어 주세요.</p>
        </BoardForm>
        {openValues.length ? <div className="field-help"><p>공개하기 전에 채울 값:</p><ul>{openValues.map((value) => <li key={value}>{value}</li>)}</ul></div> : null}
        <div className="post-actions post-actions-start">
          <button className="button button-primary" type="button" disabled={pending || edited || !item || item.published || openValues.length > 0} onClick={publish}>공개하기</button>
          <Link className="button button-soft" to={`/${key.toLowerCase()}`} target="_blank">공개된 화면 보기</Link>
        </div>
        {edited ? <p className="field-help">고친 내용을 저장한 뒤에 공개할 수 있습니다. <button className="button button-soft" type="button" disabled={pending} onClick={() => { if (window.confirm("저장하지 않은 내용을 버리고 저장된 초안을 보일까요?")) discard(); }}>고친 내용 버리기</button></p> : null}
        <details><summary>미리 보기</summary><PolicyText body={body} /></details>
      </ListState>
    </AdminPage>
  );
}
