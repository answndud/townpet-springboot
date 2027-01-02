import { TextArea } from "./components/Fields";
import { FormEvent, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { adoptionApi, ApiError, type AdoptionListing } from "./api/client";
import { BoardForm, MemberFormPage } from "./components/FormPage";
import PhotoField, { PhotoError, usePhotos } from "./components/PhotoField";
import PageState from "./components/PageState";
import { ANIMAL_BOARD_OPTIONS } from "./features/member/AnimalBoardCatalog";
import NeighborhoodField, { usePostNeighborhood } from "./features/neighborhood/NeighborhoodField";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { editingError, postingError } from "./utils/postingError";
import { draftName, useDraft } from "./hooks/useDraft";

export function AdoptionEditPage() {
  const { adoptionId = "" } = useParams();
  const { data: item, error } = useAbortableRequest<AdoptionListing>((signal) => adoptionApi.detail(adoptionId, signal), [adoptionId]);
  if (error) return <PageState message="수정할 글을 불러오지 못했습니다."><Link className="button button-soft" to={`/adoptions/${adoptionId}`}>글로</Link></PageState>;
  return item ? <AdoptionCreatePage item={item} /> : <PageState loading message="수정할 글을 불러오는 중..." />;
}

export default function AdoptionCreatePage({ item }: { item?: AdoptionListing }) {
  const navigate = useNavigate();
  const [form, setForm, clearDraft] = useDraft(draftName("adoption", item), item ? { title: item.title, description: item.description, species: item.species, breed: item.breed ?? "" } : { title: "", description: "", species: "", breed: "" });
  const [neighborhoodId, setNeighborhoodId] = usePostNeighborhood(item ? item.neighborhoodId : undefined);
  const photos = usePhotos(item ? { id: item.id, kind: "ADOPTION" } : undefined);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving) return;
    setSaving(true);
    setError(null);
    try {
      const input = { ...form, breed: form.breed.trim() || undefined, neighborhoodId: neighborhoodId || null };
      if (item) {
        await photos.save({ id: item.id, kind: "ADOPTION" });
        await adoptionApi.update(item.id, { ...input, version: item.version });
        clearDraft();
        navigate(`/adoptions/${item.id}`, { replace: true });
      } else {
        const created = await adoptionApi.create(input);
        clearDraft();
        await photos.finish({ id: created.id, kind: "ADOPTION" }, `/adoptions/${created.id}`);
      }
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(`/login?next=${encodeURIComponent(item ? `/adoptions/${item.id}/edit` : "/adoptions/new")}`);
        return;
      }
      setError(requestError instanceof PhotoError ? requestError.message : item ? editingError(requestError, "글을 고치지 못했습니다. 입력한 내용을 확인해 주세요.") : postingError(requestError, "글을 등록하지 못했습니다. 입력한 내용을 확인해 주세요."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <MemberFormPage title={item ? "입양 글 수정" : "입양 글쓰기"} note="가족을 찾는 동물을 소개해 주세요. 연락처는 적지 마세요.">
      <BoardForm onSubmit={submit} error={error} cancelHref={item ? `/adoptions/${item.id}` : "/boards/adoption"} onCancel={item ? clearDraft : undefined} submitLabel={item ? "수정 저장" : "등록"} pendingLabel={item ? "저장 중..." : "등록 중..."} pending={saving}>
        <label>제목<input required maxLength={120} value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} /></label>
        <div className="field-pair">
          <label>동물 종류<select required value={form.species} onChange={(event) => setForm({ ...form, species: event.target.value })}><option value="" disabled>종류 선택</option>{ANIMAL_BOARD_OPTIONS.map(({ code, label }) => <option key={code} value={code}>{label}</option>)}</select></label>
          <label>품종 (선택)<input maxLength={80} value={form.breed} onChange={(event) => setForm({ ...form, breed: event.target.value })} /></label>
        </div>
        <NeighborhoodField value={neighborhoodId} onChange={setNeighborhoodId} />
        <label>설명<TextArea required rows={4} maxLength={5000} placeholder="나이, 성격, 건강 상태와 바라는 환경을 적어 주세요" value={form.description} onChange={(event) => setForm({ ...form, description: event.target.value })} /></label>
        <PhotoField photos={photos} />
      </BoardForm>
    </MemberFormPage>
  );
}
