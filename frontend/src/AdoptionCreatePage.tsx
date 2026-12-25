import { FormEvent, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { adoptionApi, ApiError } from "./api/client";
import { ANIMAL_BOARD_OPTIONS } from "./features/member/AnimalBoardCatalog";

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
      setError("입양 정보 입력 오류");
    } finally {
      setSaving(false);
    }
  }

  return (
    <main className="page marketplace-page">
      <section className="marketplace-hero"><div><h1>입양 글 작성</h1></div></section>
      <form className="surface-card publication-fields" onSubmit={submit}>
        <label>제목<input required maxLength={120} value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} /></label>
        <label>설명<textarea required maxLength={5000} value={form.description} onChange={(event) => setForm({ ...form, description: event.target.value })} /></label>
        <label>동물 종류<select required value={form.species} onChange={(event) => setForm({ ...form, species: event.target.value })}><option value="" disabled>종류 선택</option>{ANIMAL_BOARD_OPTIONS.map(({ code, label }) => <option key={code} value={code}>{label}</option>)}</select></label>
        <label>품종<input maxLength={80} value={form.breed} onChange={(event) => setForm({ ...form, breed: event.target.value })} /></label>
        {error ? <p className="form-error" role="alert">{error}</p> : null}
        <div className="publication-submit-row"><Link className="publication-text-link" to="/boards/adoption">취소</Link><button className="button button-primary" disabled={saving} type="submit">{saving ? "등록 중..." : "입양 글 등록"}</button></div>
      </form>
    </main>
  );
}
