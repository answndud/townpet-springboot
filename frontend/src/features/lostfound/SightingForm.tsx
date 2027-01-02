import { DateInput, TextArea } from "../../components/Fields";
import { type FormEvent, useState } from "react";
import { useNavigate } from "react-router-dom";
import { ApiError, lostFoundApi, type LostFoundAlert, type LostFoundSighting } from "../../api/client";
import { draftName, useDraft } from "../../hooks/useDraft";
import { toDateTimeLocalValue } from "../../utils/date";
import { useNeighborhoods } from "../neighborhood/NeighborhoodField";
import PlaceSelect, { EMPTY_PLACE, placeInput } from "./PlaceSelect";
import { dongsAround, placeName } from "./regions";
import { editingError, isExamplePost, postingError } from "../../utils/postingError";

const OTHER = "other";

export default function SightingForm({ alert, item, onSubmitted }: { alert: LostFoundAlert; item?: LostFoundSighting; onSubmitted: (sighting: LostFoundSighting) => void }) {
  const navigate = useNavigate();
  const { data: neighborhoods, error: neighborhoodsError, retry: retryNeighborhoods } = useNeighborhoods();
  const nearby = new Map(dongsAround(alert).map((dong) => [dong.label, { neighborhoodId: neighborhoods?.find((entry) => entry.name === dong.district)?.id ?? "", dong: dong.label }]));
  if (alert.neighborhoodId && alert.neighborhoodName) nearby.set(alert.neighborhoodName, { neighborhoodId: alert.neighborhoodId, dong: "" });
  const [place, setPlace] = useState("");
  const [otherPlace, setOtherPlace] = useState(EMPTY_PLACE);
  const [text, setText, clearDraft] = useDraft(draftName(`sighting:${alert.id}`, item), { description: item?.description ?? "", seenAt: toDateTimeLocalValue(item ? new Date(item.seenAt) : new Date()) }, ["seenAt"]);
  const { description, seenAt } = text;
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const seen = placeInput(place === OTHER ? otherPlace : nearby.get(place) ?? EMPTY_PLACE);
    // An edit keeps the old place unless a new one is chosen.
    if (!seen && !(item && !place)) { setError("어느 동네에서 봤는지 골라 주세요."); return; }
    if (!seenAt) { setError("언제 봤는지 입력해 주세요."); return; }
    if (!description.trim()) { setError("어떤 모습이었는지 적어 주세요."); return; }
    setSaving(true);
    setError(null);
    try {
      const input = { description: description.trim(), seenAt: new Date(seenAt).toISOString() };
      const sighting = item
        ? await lostFoundApi.updateSighting(item.id, { ...input, ...seen, version: item.version })
        : await lostFoundApi.createSighting(alert.id, { ...input, ...seen! });
      setPlace(""); setOtherPlace(EMPTY_PLACE); setText({ ...text, description: "" }); clearDraft();
      onSubmitted(sighting);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) { navigate(`/login?next=/lost-found/${alert.id}/sightings/new`); return; }
      setError(item ? editingError(requestError, "제보를 고치지 못했습니다. 잠시 후 다시 시도해 주세요.") : requestError instanceof ApiError && requestError.status === 409 && !isExamplePost(requestError)
        ? "이미 끝난 글이라 제보를 더 받지 않습니다."
        : postingError(requestError, "제보를 저장하지 못했습니다. 잠시 후 다시 시도해 주세요."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <form className="sighting-form" aria-label={item ? "목격 제보 수정" : "목격 제보"} onSubmit={submit} noValidate>
      <fieldset>
        <legend>어느 동네에서 봤나요?</legend>
        <div className="place-options">
          {[...[...nearby.keys()].map((name) => [name, name]), [OTHER, "다른 동네"]].map(([value, label]) => (
            <label key={value}><input type="radio" name={item ? `place-${item.id}` : "place"} value={value} checked={place === value} onChange={() => setPlace(value)} /><span>{label}</span></label>
          ))}
        </div>
      </fieldset>
      {place === OTHER && neighborhoods ? <PlaceSelect label="동네" required neighborhoods={neighborhoods} value={otherPlace} onChange={setOtherPlace} /> : null}
      {place === OTHER && neighborhoodsError ? <p className="field-help">동네 목록을 불러오지 못했습니다. <button className="comment-action" type="button" onClick={retryNeighborhoods}>다시 불러오기</button></p> : null}
      <label>언제 봤나요?<DateInput type="datetime-local" max={toDateTimeLocalValue(new Date())} value={seenAt} onChange={(event) => setText({ ...text, seenAt: event.target.value })} /></label>
      <label>어떤 모습이었나요?<TextArea rows={3} maxLength={2000} placeholder="예: 학교 뒤 골목에서 큰길 쪽으로 걸어갔어요" value={description} onChange={(event) => setText({ ...text, description: event.target.value })} /></label>
      {error ? <p className="form-error" role="alert">{error}</p> : null}
      <div className="form-submit">
        <p>{item ? `지금 위치는 ${placeName(item)}입니다. 고르지 않으면 그대로 둡니다.` : "위치는 고른 동네까지만 공개됩니다."}</p>
        <button className="button button-primary" type="submit" disabled={saving}>{item ? saving ? "저장 중..." : "수정 저장" : saving ? "등록 중..." : "제보 등록"}</button>
      </div>
    </form>
  );
}
