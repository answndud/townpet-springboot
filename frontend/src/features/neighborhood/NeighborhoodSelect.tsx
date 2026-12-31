import { useState } from "react";
import type { Neighborhood } from "../../api/client";
import { regionOf, regionsOf } from "./regions";

/** Asks for the province first, because one list of every city and district is too long to scroll. */
export default function NeighborhoodSelect({ label, required = false, filter = false, neighborhoods, value, onChange }: { label: string; required?: boolean; filter?: boolean; neighborhoods: Neighborhood[]; value: string; onChange: (id: string) => void }) {
  const [chosenRegion, setChosenRegion] = useState("");
  const chosen = neighborhoods.find((item) => item.id === value);
  const region = chosen ? regionOf(chosen) : chosenRegion;
  const inRegion = neighborhoods.filter((item) => regionOf(item) === region);

  function chooseRegion(next: string) {
    const items = neighborhoods.filter((item) => regionOf(item) === next);
    setChosenRegion(next);
    onChange(items.length === 1 ? items[0].id : "");
  }

  return (
    <div className="field-pair" role="group" aria-label={label}>
      <label><span>{label}{required || filter ? "" : " (선택)"}</span>
        <select required={required} value={region} onChange={(event) => chooseRegion(event.target.value)}>
          <option value="">{filter ? "전체 지역" : required ? "골라 주세요" : "고르지 않음"}</option>
          {regionsOf(neighborhoods).map((name) => <option key={name}>{name}</option>)}
        </select>
      </label>
      {region ? (
        <label><span>시·군·구</span>
          <select required value={value} onChange={(event) => { setChosenRegion(region); onChange(event.target.value); }}>
            <option value="">{filter ? "시·군·구" : "골라 주세요"}</option>
            {inRegion.map((item) => <option key={item.id} value={item.id}>{item.name.slice(region.length).trim() || item.name}</option>)}
          </select>
        </label>
      ) : null}
    </div>
  );
}
