import { type FormEvent, useState } from "react";
import { useNavigate } from "react-router-dom";
import { ApiError, lostFoundApi, type LostFoundAlert, type LostFoundSighting } from "../../api/client";
import { toDateTimeLocalValue } from "../../utils/date";
import { NEIGHBORHOODS, nearbyNeighborhoods } from "./regions";

const OTHER = "other";
const COORDINATES = "coordinates";

function coordinate(value: string, limit: number) {
  const number = Number(value);
  return value.trim() && Number.isFinite(number) && Math.abs(number) <= limit ? number : null;
}

export default function SightingForm({ alert, onSubmitted }: { alert: LostFoundAlert; onSubmitted: (sighting: LostFoundSighting) => void }) {
  const navigate = useNavigate();
  const nearby = nearbyNeighborhoods(alert.approximateLocation, 5);
  const [place, setPlace] = useState("");
  const [otherPlace, setOtherPlace] = useState("");
  const [latitude, setLatitude] = useState("");
  const [longitude, setLongitude] = useState("");
  const [seenAt, setSeenAt] = useState(() => toDateTimeLocalValue(new Date()));
  const [description, setDescription] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const chosen = place === OTHER ? otherPlace : place;

  function location() {
    if (chosen !== COORDINATES) return NEIGHBORHOODS.find((item) => item.label === chosen) ?? null;
    const typed = { latitude: coordinate(latitude, 90), longitude: coordinate(longitude, 180) };
    return typed.latitude === null || typed.longitude === null ? null : { latitude: typed.latitude, longitude: typed.longitude };
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const seen = location();
    if (!seen) { setError(chosen === COORDINATES ? "위도와 경도를 숫자로 입력해 주세요." : "어느 동네에서 봤는지 골라 주세요."); return; }
    if (!seenAt) { setError("언제 봤는지 입력해 주세요."); return; }
    if (!description.trim()) { setError("어떤 모습이었는지 적어 주세요."); return; }
    setSaving(true);
    setError(null);
    try {
      const sighting = await lostFoundApi.createSighting(alert.id, {
        description: description.trim(),
        latitude: seen.latitude,
        longitude: seen.longitude,
        seenAt: new Date(seenAt).toISOString(),
      });
      setPlace(""); setOtherPlace(""); setLatitude(""); setLongitude(""); setDescription("");
      onSubmitted(sighting);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) { navigate(`/login?next=/lost-found/${alert.id}/sightings/new`); return; }
      setError(requestError instanceof ApiError && requestError.status === 409
        ? "이미 끝난 글이라 제보를 더 받지 않습니다."
        : "제보를 저장하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <form className="sighting-form" aria-label="목격 제보" onSubmit={submit} noValidate>
      <fieldset>
        <legend>어느 동네에서 봤나요?</legend>
        <div className="place-options">
          {[...nearby.map((item) => [item.label, item.label]), [OTHER, "다른 동네"]].map(([value, label]) => (
            <label key={value}><input type="radio" name="place" value={value} checked={place === value} onChange={() => setPlace(value)} /><span>{label}</span></label>
          ))}
        </div>
      </fieldset>
      {place === OTHER ? (
        <label>동네 이름
          <select value={otherPlace} onChange={(event) => setOtherPlace(event.target.value)}>
            <option value="">골라 주세요</option>
            {NEIGHBORHOODS.filter((item) => !nearby.includes(item)).map((item) => <option key={item.label}>{item.label}</option>)}
            <option value={COORDINATES}>목록에 없음 (지도 좌표 입력)</option>
          </select>
        </label>
      ) : null}
      {chosen === COORDINATES ? (
        <div className="lostfound-coordinate-grid">
          <label>위도<input inputMode="decimal" value={latitude} onChange={(event) => setLatitude(event.target.value)} /></label>
          <label>경도<input inputMode="decimal" value={longitude} onChange={(event) => setLongitude(event.target.value)} /></label>
        </div>
      ) : null}
      <label>언제 봤나요?<input type="datetime-local" value={seenAt} onChange={(event) => setSeenAt(event.target.value)} /></label>
      <label>어떤 모습이었나요?<textarea rows={3} maxLength={2000} placeholder="예: 학교 뒤 골목에서 큰길 쪽으로 걸어갔어요" value={description} onChange={(event) => setDescription(event.target.value)} /></label>
      {error ? <p className="form-error" role="alert">{error}</p> : null}
      <div className="form-submit">
        <p>공개되는 위치는 약 250m 범위로 흐려집니다.</p>
        <button className="button button-primary" type="submit" disabled={saving}>{saving ? "등록 중..." : "제보 등록"}</button>
      </div>
    </form>
  );
}
