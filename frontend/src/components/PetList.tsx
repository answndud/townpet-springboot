import type { Pet } from "../api/client";

const SPECIES: Record<string, string> = { DOG: "강아지", CAT: "고양이", OTHER: "기타" };

export default function PetList({ pets }: { pets: Pet[] }) {
  if (!pets.length) return <p className="list-state">등록한 반려동물이 없습니다.</p>;
  return <ul className="pet-list">{pets.map((pet) => <li key={pet.id}><strong>{pet.name}</strong><span>{SPECIES[pet.species] ?? pet.species}</span></li>)}</ul>;
}
