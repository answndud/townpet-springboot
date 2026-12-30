import { FormEvent, useState } from "react";
import { useNavigate } from "react-router-dom";
import { adoptionApi, ApiError } from "./api/client";
import FormPage, { BoardForm } from "./components/FormPage";
import { ANIMAL_BOARD_OPTIONS } from "./features/member/AnimalBoardCatalog";
import { postingError } from "./utils/postingError";

export default function AdoptionCreatePage() {
  const navigate = useNavigate();
  const [form, setForm] = useState({ title: "", description: "", species: "", breed: "" });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving) return;
    setSaving(true);
    setError(null);
    try {
      const item = await adoptionApi.create({
        ...form,
        breed: form.breed.trim() || undefined,
      });
      navigate(`/adoptions/${item.id}`);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(`/login?next=${encodeURIComponent("/adoptions/new")}`);
        return;
      }
      setError(postingError(requestError, "글을 등록하지 못했습니다. 입력한 내용을 확인해 주세요."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <FormPage title="입양 글 작성" note="가족을 찾는 동물을 소개해 주세요. 연락처는 적지 마세요.">
      <BoardForm onSubmit={submit} error={error} cancelHref="/boards/adoption" submitLabel="입양 글 등록" pendingLabel="등록 중..." pending={saving}>
        <label>제목<input required maxLength={120} value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} /></label>
        <div className="field-pair">
          <label>동물 종류<select required value={form.species} onChange={(event) => setForm({ ...form, species: event.target.value })}><option value="" disabled>종류 선택</option>{ANIMAL_BOARD_OPTIONS.map(({ code, label }) => <option key={code} value={code}>{label}</option>)}</select></label>
          <label>품종 (선택)<input maxLength={80} value={form.breed} onChange={(event) => setForm({ ...form, breed: event.target.value })} /></label>
        </div>
        <label>설명<textarea required rows={8} maxLength={5000} placeholder="나이, 성격, 건강 상태와 바라는 환경을 적어 주세요" value={form.description} onChange={(event) => setForm({ ...form, description: event.target.value })} /></label>
      </BoardForm>
    </FormPage>
  );
}
