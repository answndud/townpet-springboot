import type { Pet } from "../api/client";
import { ANIMAL_BOARD_OPTIONS } from "../features/member/AnimalBoardCatalog";

const speciesLabel = (code: string) => ANIMAL_BOARD_OPTIONS.find((option) => option.code === code)?.label ?? (code === "OTHER" ? "기타" : code);

export default function PetList({ pets }: { pets: Pet[] }) {
  if (!pets.length) return <p className="section-note">등록한 반려동물이 없습니다.</p>;
  return <ul className="pet-list">{pets.map((pet) => <li key={pet.id}><strong>{pet.name}</strong><span>{speciesLabel(pet.species)}</span></li>)}</ul>;
}
