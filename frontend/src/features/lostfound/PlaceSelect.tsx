import { NEIGHBORHOODS } from "./regions";

const COORDINATES = "coordinates";

export type Place = { name: string; latitude: string; longitude: string };
export const EMPTY_PLACE: Place = { name: "", latitude: "", longitude: "" };

function coordinate(value: string, limit: number) {
  const number = Number(value);
  return value.trim() && Number.isFinite(number) && Math.abs(number) <= limit ? number : null;
}

/** The chosen point, or null while nothing usable has been chosen. */
export function placePoint(place: Place) {
  if (place.name !== COORDINATES) {
    const known = NEIGHBORHOODS.find((item) => item.label === place.name);
    return known ? { latitude: known.latitude, longitude: known.longitude } : null;
  }
  const latitude = coordinate(place.latitude, 90);
  const longitude = coordinate(place.longitude, 180);
  return latitude === null || longitude === null ? null : { latitude, longitude };
}

/** Lets a person name a neighbourhood; coordinates are only for places outside the list. */
export default function PlaceSelect({ label, value, onChange, exclude = [] }: { label: string; value: Place; onChange: (place: Place) => void; exclude?: string[] }) {
  return (
    <>
      <label>{label}
        <select value={value.name} onChange={(event) => onChange({ ...value, name: event.target.value })}>
          <option value="">골라 주세요</option>
          {NEIGHBORHOODS.filter((item) => !exclude.includes(item.label)).map((item) => <option key={item.label}>{item.label}</option>)}
          <option value={COORDINATES}>목록에 없음 (지도 좌표 입력)</option>
        </select>
      </label>
      {value.name === COORDINATES ? (
        <div className="field-pair">
          <label>위도<input inputMode="decimal" value={value.latitude} onChange={(event) => onChange({ ...value, latitude: event.target.value })} /></label>
          <label>경도<input inputMode="decimal" value={value.longitude} onChange={(event) => onChange({ ...value, longitude: event.target.value })} /></label>
        </div>
      ) : null}
    </>
  );
}
