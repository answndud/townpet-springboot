import { useLayoutEffect, useRef } from "react";
import { ANIMAL_BOARD_OPTIONS } from "./AnimalBoardCatalog";

const ANIMAL_COMMUNITY_CODES = new Set(ANIMAL_BOARD_OPTIONS.map((option) => option.code));

export function initialAnimalCommunityCodes(searchParams: URLSearchParams, fallback?: string) {
  const code = (searchParams.get("animal") ?? fallback ?? "").trim().toUpperCase();
  return ANIMAL_COMMUNITY_CODES.has(code) ? [code] : [];
}

/** The animal boards a post also appears on, all in sight; any number of them, or none. */
export default function AnimalCommunitySelector({ value, onChange }: { value: string[]; onChange: (codes: string[]) => void }) {
  const selected = new Set(value);
  const row = useRef<HTMLDivElement>(null);
  // A phone shows one row that scrolls sideways; a board chosen by the address must be in sight.
  useLayoutEffect(() => {
    const chosen = row.current?.querySelector<HTMLElement>("input:checked")?.parentElement;
    if (row.current && chosen) row.current.scrollLeft = chosen.offsetLeft - (row.current.clientWidth - chosen.offsetWidth) / 2;
  }, []);

  function toggle(code: string) {
    onChange(selected.has(code) ? value.filter((item) => item !== code) : [...value, code]);
  }

  return (
    <fieldset className="choice-field">
      <legend>동물 게시판 (선택)</legend>
      <div className="choices choices-row" ref={row}>
        {ANIMAL_BOARD_OPTIONS.map(({ code, label }) => (
          <label key={code}><input type="checkbox" checked={selected.has(code)} onChange={() => toggle(code)} /><span>{label}</span></label>
        ))}
      </div>
      <p className="field-help">고른 동물의 게시판에도 글이 보입니다. 여러 개 고를 수 있습니다.</p>
    </fieldset>
  );
}
