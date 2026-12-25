import { FormEvent, useState } from "react";
import { useNavigate } from "react-router-dom";
import { ApiError, apiMutate } from "./api/client";
import FormPage, { BoardForm } from "./components/FormPage";

export default function CorrectionCreatePage() {
  const navigate = useNavigate();
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!title.trim() || !body.trim()) {
      setError("제목과 정정할 내용을 모두 적어 주세요.");
      return;
    }
    setSaving(true);
    setError(null);
    try {
      await apiMutate("/api/corrections", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ title: title.trim(), body: body.trim() }),
      });
      navigate("/", { replace: true });
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) {
        navigate("/login?next=/corrections/new");
      } else {
        setError("정정 요청을 등록하지 못했습니다.");
      }
    } finally {
      setSaving(false);
    }
  }

  return (
    <FormPage title="정보 정정 요청" note="틀린 정보를 알려 주시면 운영팀이 확인합니다.">
      <BoardForm onSubmit={submit} noValidate error={error} cancelHref="/" submitLabel="정정 요청 보내기" pendingLabel="보내는 중..." pending={saving}>
        <label>제목<input maxLength={120} value={title} onChange={(event) => setTitle(event.target.value)} /></label>
        <label>정정 내용<textarea rows={8} maxLength={2000} placeholder="어느 글의 무엇이 틀렸고, 맞는 내용은 무엇인지 적어 주세요" value={body} onChange={(event) => setBody(event.target.value)} /></label>
      </BoardForm>
    </FormPage>
  );
}
