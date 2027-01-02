import { TextArea } from "./components/Fields";
import { type FormEvent, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { ApiError, inquiryApi } from "./api/client";
import { useAuth } from "./auth/AuthContext";
import FormPage, { BoardForm } from "./components/FormPage";

export default function ContactPage({ correction = false }: { correction?: boolean }) {
  const { status } = useAuth();
  const [searchParams] = useSearchParams();
  const about = searchParams.get("about") ?? "";
  const [title, setTitle] = useState(about ? `[정정] ${about}`.slice(0, 120) : "");
  const [body, setBody] = useState("");
  const [replyEmail, setReplyEmail] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [sent, setSent] = useState(false);
  const member = status === "authenticated";

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!title.trim() || !body.trim()) { setError("제목과 내용을 모두 적어 주세요."); return; }
    setSaving(true); setError(null);
    try {
      await inquiryApi.create({ kind: correction ? "CORRECTION" : "INQUIRY", title: title.trim(), body: body.trim(), replyEmail: member ? undefined : replyEmail.trim() || undefined });
      setSent(true);
    } catch (requestError) {
      setError(requestError instanceof ApiError && requestError.status === 429 ? "짧은 시간에 많이 보냈습니다. 한 시간 뒤에 다시 시도해 주세요." : requestError instanceof ApiError && requestError.status === 400 && replyEmail.trim() ? "이메일 주소를 확인해 주세요." : "보내지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally { setSaving(false); }
  }

  if (sent) return (
    <FormPage title={correction ? "정정 요청을 보냈습니다" : "문의를 보냈습니다"} note={member ? "답변은 알림과 내 문의에서 볼 수 있습니다." : replyEmail.trim() ? "운영자가 답변하면 적어 주신 이메일로 보내 드립니다." : "운영자가 확인하겠습니다."}>
      <div className="form-buttons">{member ? <Link className="button button-soft" to="/contact/mine">내 문의 보기</Link> : null}<Link className="button button-primary" to="/">첫 화면으로</Link></div>
    </FormPage>
  );
  return (
    <FormPage title={correction ? "정보 정정 요청" : "문의하기"} note={correction ? "틀린 정보를 알려 주시면 운영자가 확인합니다." : "불편한 점, 오류, 권리 침해 신고를 운영자에게 보냅니다."}>
      <BoardForm onSubmit={submit} noValidate error={error} cancelHref="/" submitLabel="보내기" pendingLabel="보내는 중..." pending={saving}>
        <label>제목<input maxLength={120} value={title} onChange={(event) => setTitle(event.target.value)} /></label>
        <label>내용<TextArea rows={8} maxLength={2000} placeholder={correction ? "무엇이 틀렸고, 맞는 내용은 무엇인지 적어 주세요" : undefined} value={body} onChange={(event) => setBody(event.target.value)} /></label>
        {member || status === "loading" ? null : <label>답변 받을 이메일 (선택)<input type="email" inputMode="email" autoComplete="email" spellCheck={false} maxLength={320} value={replyEmail} onChange={(event) => setReplyEmail(event.target.value)} /></label>}
        {member ? <p className="field-help"><Link to="/contact/mine">내 문의</Link>에서 보낸 문의와 답변을 볼 수 있습니다.</p> : <p className="field-help">이메일은 답변을 보내는 데만 쓰고, 보낸 뒤 바로 지웁니다. 늦어도 90일 뒤에는 지웁니다. 내용에 전화번호 같은 개인정보는 적지 마세요.</p>}
      </BoardForm>
    </FormPage>
  );
}
