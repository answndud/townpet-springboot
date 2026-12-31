import type { Neighborhood } from "../../api/client";
import NeighborhoodSelect from "../neighborhood/NeighborhoodSelect";
import { DONGS } from "./regions";

export type Place = { neighborhoodId: string; dong: string };
export const EMPTY_PLACE: Place = { neighborhoodId: "", dong: "" };

/** What to send, or null while nothing has been chosen. Without a dong there is no point to send. */
export function placeInput({ neighborhoodId, dong }: Place) {
  const known = DONGS.find((item) => item.label === dong);
  if (!neighborhoodId && !known) return null;
  return { ...(neighborhoodId ? { neighborhoodId } : {}), ...(known ? { latitude: known.latitude, longitude: known.longitude } : {}) };
}

export default function PlaceSelect({ label, neighborhoods, required, value, onChange }: { label: string; neighborhoods: Neighborhood[]; required: boolean; value: Place; onChange: (place: Place) => void }) {
  const district = neighborhoods.find((item) => item.id === value.neighborhoodId)?.name;
  const dongs = DONGS.filter((item) => item.district === district);
  return (
    <>
      <NeighborhoodSelect label={label} required={required} neighborhoods={neighborhoods} value={value.neighborhoodId} onChange={(neighborhoodId) => onChange({ neighborhoodId, dong: "" })} />
      {dongs.length ? (
        <label>동 (선택)
          <select value={value.dong} onChange={(event) => onChange({ ...value, dong: event.target.value })}>
            <option value="">모르거나 목록에 없음</option>
            {dongs.map((item) => <option key={item.label}>{item.label}</option>)}
          </select>
        </label>
      ) : null}
    </>
  );
}
