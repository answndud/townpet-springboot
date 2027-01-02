import type { FeedItem, Publication } from "../../api/client";
import { ANIMAL_BOARD_GROUPS, ANIMAL_BOARD_OPTIONS } from "../member/AnimalBoardCatalog";

/** What a review is about. Hospital reviews have pages of their own, with a rating and an address. */
export const REVIEW_KINDS = [
  { type: "HOSPITAL_REVIEW", code: "hospital", label: "병원" },
  { type: "FOOD_REVIEW", code: "food", label: "사료" },
  { type: "PRODUCT_REVIEW", code: "product", label: "물건" },
  { type: "PLACE_REVIEW", code: "place", label: "장소" },
  { type: "GROOMING_REVIEW", code: "grooming", label: "미용" },
] as const;

/** The types of every review, as the feed takes them. */
export const REVIEW_TYPES = REVIEW_KINDS.map(({ type }) => type).join();

export function isReview(type: string) {
  return REVIEW_KINDS.some((kind) => kind.type === type);
}

export function reviewPath(type: string) {
  const kind = REVIEW_KINDS.find((candidate) => candidate.type === type);
  return !kind ? "/reviews" : kind.code === "hospital" ? "/hospital-reviews" : `/reviews?kind=${kind.code}`;
}

export const TYPE_LABELS: Record<string, string> = {
  FREE_BOARD: "자유",
  QA_QUESTION: "질문",
  PET_SHOWCASE: "자랑",
  ADOPTION: "입양",
  LOST_FOUND: "찾습니다",
  GATHERING: "모임",
  MARKETPLACE: "거래",
  CARE_REQUEST: "돌봄",
  VOLUNTEER: "봉사",
  LOCAL_GUIDE: "가이드",
  WELFARE: "복지",
  CARE: "가이드",
  ...Object.fromEntries(REVIEW_KINDS.map(({ type, label }) => [type, `${label} 리뷰`])),
};

/** On the board of one animal, the kind of post says more than the animal's name on every row. */
export const TYPE_LEAD = { label: "분류", text: (item: FeedItem) => TYPE_LABELS[item.type] ?? "소식" };

export function animalLabel(code: string) {
  return ANIMAL_BOARD_OPTIONS.find((option) => option.code === code)?.label ?? code;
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

/** The rows of boards in the menu, in groups: everything, finding someone, and things to read. */
export const BOARD_LINKS: BoardLink[][] = [
  [
    { label: "전체", href: "/" },
    { label: "인기", href: "/?view=popular", covers: ["/best"] },
  ],
  [
    { label: "찾습니다", href: "/lost-found", covers: ["/boards/lost-found"] },
    { label: "입양", href: "/boards/adoption", covers: ["/adoptions"] },
    { label: "거래", href: "/marketplace" },
    { label: "모임", href: "/gatherings", covers: ["/boards/gatherings"] },
    { label: "돌봄", href: "/care", covers: ["/boards/care"] },
    { label: "봉사", href: "/volunteer", covers: ["/boards/volunteer"] },
  ],
  [
    { label: "가이드", href: "/guides" },
    { label: "동네", href: "/campaigns/neighborhood-map", covers: ["/towns"] },
  ],
];

/** The boards that open below the row, so that the row itself stays short. */
export const BOARD_MENUS: Array<{ label: string; links: BoardLink[] }> = [
  {
    label: "리뷰",
    links: [
      { label: "전체 리뷰", href: "/reviews" },
      ...REVIEW_KINDS.map(({ type, label }) => ({ label: `${label} 리뷰`, href: reviewPath(type), covers: type === "HOSPITAL_REVIEW" ? ["/boards/hospital-reviews"] : [] })),
    ],
  },
  { label: "동물", links: ["DOG", "CAT", "BIRD", "REPTILE", "SMALL_ANIMAL", "AQUARIUM_FISH", "ARTHROPOD_INSECT"].map(animal) },
];
