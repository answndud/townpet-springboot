import { FormEvent, useEffect, useRef, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { ApiError, catalogApi, memberApi } from "./api/client";
import type { Member, Neighborhood } from "./api/client";
import { useAuth } from "./auth/AuthContext";
import FormPage, { BoardForm } from "./components/FormPage";
import PageState from "./components/PageState";
import { ANIMAL_BOARD_OPTIONS } from "./features/member/AnimalBoardCatalog";
import NeighborhoodSelect from "./features/neighborhood/NeighborhoodSelect";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { internalPath } from "./utils/nextPath";

type PetDraft = {
  key: string;
  name: string;
  species: string;
};

export default function OnboardingPage() {
  const navigate = useNavigate();
  const next = internalPath(useSearchParams()[0].get("next"));
  const { member, status: authStatus, updateMember } = useAuth();
  const { data: neighborhoods, error: neighborhoodError, loading: neighborhoodsLoading } = useAbortableRequest<Neighborhood[]>((signal) => catalogApi.neighborhoods(signal), []);
  const [bio, setBio] = useState("");
  const [neighborhoodId, setNeighborhoodId] = useState("");
  const [pets, setPets] = useState<PetDraft[]>([]);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const nextPetKey = useRef(0);
  const createPetDraft = (name = "", species = "DOG"): PetDraft => {
    nextPetKey.current += 1;
    return { key: `pet-${nextPetKey.current}`, name, species };
  };
  const savedMember = useRef<Member | null>(null);
  const loading = authStatus === "loading" || neighborhoodsLoading;
  useEffect(() => {
    if (authStatus === "anonymous") { navigate("/login?next=/onboarding", { replace: true }); return; }
    if (member?.role === "MODERATOR") { navigate("/admin", { replace: true }); return; }
    // Our own save must not overwrite what was typed while it was in flight.
    if (!member || !neighborhoods || member === savedMember.current) return;
    setBio(member.bio ?? "");
    setNeighborhoodId(member.neighborhoodId ?? "");
    setPets(member.pets.map((pet) => createPetDraft(pet.name, pet.species)));
  }, [member, authStatus, navigate, neighborhoods]);
  useEffect(() => { if (authStatus === "error" || neighborhoodError) setError("설정을 불러오지 못했습니다."); }, [authStatus, neighborhoodError]);

  function updatePet(key: string, field: "name" | "species", value: string) {
    setPets((current) =>
      current.map((pet) => (pet.key === key ? { ...pet, [field]: value } : pet)),
    );
    setSaved(false);
  }

  function removePet(key: string) {
    setPets((current) => current.filter((pet) => pet.key !== key));
    setSaved(false);
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSaved(false);
    if (pets.some((pet) => !pet.name.trim())) { setError("이름이 빈 반려동물이 있습니다. 이름을 적거나 삭제한 뒤 저장해 주세요."); return; }
    setSaving(true);
    setError(null);
    try {
      const updated = await memberApi.updateOnboarding({
        bio: bio.trim(),
        neighborhoodId: neighborhoodId || null,
        pets: pets.map((pet) => ({ name: pet.name.trim(), species: pet.species })),
      });
      savedMember.current = updated;
      updateMember(updated);
      if (next) { navigate(next, { replace: true }); return; }
      setSaved(true);
    } catch (requestError) {
      setError(
        requestError instanceof ApiError && ["BANNED_WORD", "TOO_MANY_LINKS"].includes(requestError.problem.code ?? "")
          ? "소개에 쓸 수 없는 단어나 링크가 있습니다. 소개를 고쳐 주세요."
          : requestError instanceof ApiError && requestError.problem.code === "MEMBER_WRITING_OFF"
          ? "운영자가 문제를 확인하는 동안 소개를 바꿀 수 없습니다. 소개를 그대로 두면 다른 설정은 저장됩니다."
          : requestError instanceof ApiError && requestError.status === 400
          ? "반려동물 이름을 확인해 주세요."
          : "설정을 저장하지 못했습니다. 잠시 후 다시 시도해 주세요.",
      );
    } finally {
      setSaving(false);
    }
  }

  if (loading) return <PageState loading message="설정을 불러오는 중..." />;
  if (error && !member) return <PageState message={error}><Link className="button button-primary" to="/login?next=/onboarding">로그인으로 이동</Link></PageState>;

  return (
    <FormPage title="내 동네와 반려동물 설정">
      <BoardForm onSubmit={save} error={error} submitLabel="설정 저장" pendingLabel="저장 중..." pending={saving} noValidate>
        <NeighborhoodSelect label="대표 동네" neighborhoods={neighborhoods ?? []} value={neighborhoodId} onChange={(id) => { setNeighborhoodId(id); setSaved(false); }} />
        <label>
          소개 (선택)
          <textarea rows={3} maxLength={500} value={bio} onChange={(event) => { setBio(event.target.value); setSaved(false); }} />
          <span className="field-help">{bio.length}/500</span>
        </label>
        <section>
          <div className="section-heading"><h2>반려동물</h2><span className="toolbar-note">{pets.length}/10마리</span></div>
          {pets.map((pet, index) => (
            <fieldset key={pet.key} className="pet-row">
              <legend className="visually-hidden">반려동물 {index + 1}</legend>
              <label>이름<input required maxLength={40} value={pet.name} onChange={(event) => updatePet(pet.key, "name", event.target.value)} /></label>
              <label>종류<select value={pet.species} onChange={(event) => updatePet(pet.key, "species", event.target.value)}>{ANIMAL_BOARD_OPTIONS.map((option) => <option key={option.code} value={option.code}>{option.label}</option>)}{pet.species === "OTHER" ? <option value="OTHER">기타</option> : null}</select></label>
              <button type="button" className="button button-soft" onClick={() => removePet(pet.key)} aria-label={`반려동물 ${index + 1} 삭제`}>삭제</button>
            </fieldset>
          ))}
          {pets.length ? null : <p className="section-note">등록한 반려동물이 없습니다.</p>}
          <button type="button" className="button button-soft add-pet" disabled={pets.length >= 10} onClick={() => setPets((current) => [...current, createPetDraft()])}>반려동물 추가</button>
        </section>
        {saved ? <p className="action-notice start" role="status">내 동네와 반려동물 정보가 저장되었습니다. <Link to="/profile">프로필 보기</Link></p> : null}
      </BoardForm>
    </FormPage>
  );
}
