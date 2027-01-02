import { animalLabel } from "../community/boards";
import { ANIMAL_BOARD_OPTIONS } from "./AnimalBoardCatalog";

const ANIMAL_COMMUNITY_CODES = new Set(ANIMAL_BOARD_OPTIONS.map((option) => option.code));

export function initialAnimalCommunityCodes(searchParams: URLSearchParams, fallback?: string) {
  const code = (searchParams.get("animal") ?? fallback ?? "").trim().toUpperCase();
  return ANIMAL_COMMUNITY_CODES.has(code) ? [code] : [];
}

type AnimalCommunitySelectorProps = {
  value: string[];
  onChange: (codes: string[]) => void;
  label?: string;
  help?: string;
};

export default function AnimalCommunitySelector({
  value,
  onChange,
  label = "동물 게시판 분류",
  help = "고른 동물의 게시판에도 글이 보입니다.",
}: AnimalCommunitySelectorProps) {
  const selected = new Set(value);

  function toggle(code: string) {
    onChange(selected.has(code) ? value.filter((item) => item !== code) : [...value, code]);
  }

  return (
    <details className="animal-community-picker">
      <summary><span>동물 게시판 (선택)</span><small>{ANIMAL_BOARD_OPTIONS.filter((option) => selected.has(option.code)).map((option) => animalLabel(option.code)).join(", ") || "고르지 않음"}</small></summary>
    <fieldset className="animal-community-selector">
      <legend>{label}</legend>
      <p className="field-help">{help}</p>
      <div className="choices">
        {ANIMAL_BOARD_OPTIONS.map((option) => (
          <label key={option.code}><input type="checkbox" checked={selected.has(option.code)} onChange={() => toggle(option.code)} /><span>{animalLabel(option.code)}</span></label>
        ))}
      </div>
    </fieldset>
    </details>
  );
}
