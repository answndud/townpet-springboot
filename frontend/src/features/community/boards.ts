import type { FeedItem, Publication } from "../../api/client";
import { ANIMAL_BOARD_GROUPS, ANIMAL_BOARD_OPTIONS } from "../member/AnimalBoardCatalog";

const SHORT_ANIMAL_LABELS: Record<string, string> = {
  BIRD: "새",
  AQUARIUM_FISH: "물고기",
  ARTHROPOD_INSECT: "곤충",
};

export const TYPE_LABELS: Record<string, string> = {
  FREE_BOARD: "자유",
  QA_QUESTION: "질문",
  PET_SHOWCASE: "자랑",
  PRODUCT_REVIEW: "용품 후기",
  ADOPTION: "입양",
  LOST_FOUND: "찾습니다",
  HOSPITAL_REVIEW: "병원 후기",
  GATHERING: "모임",
  MARKETPLACE: "거래",
  CARE_REQUEST: "돌봄",
  VOLUNTEER: "봉사",
  LOCAL_GUIDE: "가이드",
  WELFARE: "복지",
  CARE: "가이드",
};

/** On the board of one animal, the kind of post says more than the animal's name on every row. */
export const TYPE_LEAD = { label: "분류", text: (item: FeedItem) => TYPE_LABELS[item.type] ?? "소식" };

export function animalLabel(code: string) {
  return SHORT_ANIMAL_LABELS[code] ?? ANIMAL_BOARD_OPTIONS.find((option) => option.code === code)?.label ?? code;
}

export function animalBoardPath(code: string) {
  return `/animals/${code.toLowerCase()}`;
}

/** Boards that share one menu entry, such as every reptile board under 파충류. */
export function siblingBoards(code: string) {
  const group = ANIMAL_BOARD_GROUPS.find((candidate) => candidate.options.some((option) => option.code === code));
  return !group || code === "DOG" || code === "CAT" ? [] : group.options.map((option) => option.code);
}

export function boardLabel(item: Pick<FeedItem, "type" | "animalInterestCode"> & { animalCode?: string | null; kind?: string }) {
  const animal = item.animalInterestCode ?? item.animalCode;
  return animal && (item.kind ?? "PUBLICATION") === "PUBLICATION" ? animalLabel(animal) : TYPE_LABELS[item.type] ?? "소식";
}

export function publicationAnimal(publication: Publication) {
  return publication.animalInterestCode ?? publication.animalCommunityCodes?.[0] ?? null;
}

export type BoardLink = { label: string; href: string; covers?: string[] };

const animal = (code: string): BoardLink => ({
  label: animalLabel(code),
  href: animalBoardPath(code),
  covers: siblingBoards(code).map(animalBoardPath),
});

/** The boards most people look for come first, so that a phone shows them without scrolling; the other animals follow. */
export const BOARD_LINKS: { main: BoardLink[]; otherAnimals: BoardLink[] } = {
  main: [
    { label: "전체", href: "/" },
    { label: "인기", href: "/?view=popular", covers: ["/best"] },
    { label: "찾습니다", href: "/lost-found", covers: ["/boards/lost-found"] },
    animal("DOG"),
    animal("CAT"),
    { label: "거래", href: "/marketplace" },
    { label: "모임", href: "/gatherings", covers: ["/boards/gatherings"] },
    { label: "돌봄", href: "/care", covers: ["/boards/care"] },
    { label: "입양", href: "/boards/adoption", covers: ["/adoptions"] },
    { label: "병원 후기", href: "/hospital-reviews", covers: ["/boards/hospital-reviews"] },
    { label: "봉사", href: "/volunteer", covers: ["/boards/volunteer"] },
    { label: "가이드", href: "/guides" },
    { label: "동네", href: "/campaigns/neighborhood-map", covers: ["/towns"] },
  ],
  otherAnimals: ["BIRD", "REPTILE", "SMALL_ANIMAL", "AQUARIUM_FISH", "ARTHROPOD_INSECT"].map(animal),
};
