import type { Publication } from "../../api/client";
import { draftName, useDraft } from "../../hooks/useDraft";
import { initialAnimalCommunityCodes } from "../member/AnimalCommunitySelector";

export type BoardType = Publication["type"];

/** The board a "?board=" address asks for. */
export function initialBoardType(searchParams: URLSearchParams): BoardType {
  const board = searchParams.get("board");
  return board === "questions" ? "QA_QUESTION" : board === "showcase" ? "PET_SHOWCASE" : board === "product-reviews" ? "PRODUCT_REVIEW" : "FREE_BOARD";
}

/** The fields of a post with its boards. A new post starts on the boards its address asks for. */
export function usePostDraft(searchParams: URLSearchParams, item?: Publication) {
  const [form, setForm, clear] = useDraft(draftName("post", item), item
    ? { title: item.title, body: item.body, type: item.type as string, animals: (item.animalCommunityCodes ?? (item.animalInterestCode ? [item.animalInterestCode] : [])).join() }
    : { title: searchParams.get("breed") ? `${searchParams.get("breed")} ` : "", body: "", type: initialBoardType(searchParams) as string, animals: initialAnimalCommunityCodes(searchParams).join() }, ["type", "animals"]);
  const values = { title: form.title, body: form.body, type: form.type as BoardType, animals: form.animals ? form.animals.split(",") : [] };
  function change(changes: Partial<typeof values>) {
    const next = { ...values, ...changes };
    setForm({ ...next, animals: next.animals.join() });
  }
  return [values, change, clear] as const;
}

/** A breed board is a search for the name of the breed, so a post without the name would not be on it. */
export function breedNote(searchParams: URLSearchParams) {
  const breed = searchParams.get("breed");
  return breed ? ` 제목이나 내용에 "${breed}"라는 말이 있어야 품종 게시판에 보입니다.` : "";
}

/** What the server needs to put a new post on its boards; a plain free-board post needs nothing. */
export function boardInput(type: BoardType, animalCommunityCodes: string[]) {
  return {
    ...(type !== "FREE_BOARD" ? { type } : {}),
    ...(animalCommunityCodes.length ? { animalInterestCode: animalCommunityCodes[0], animalCommunityCodes } : {}),
  };
}

export default function BoardTypeField({ value, onChange }: { value: BoardType; onChange: (value: BoardType) => void }) {
  return <label>분류<select value={value} onChange={(event) => onChange(event.target.value as BoardType)}><option value="FREE_BOARD">자유게시판</option><option value="QA_QUESTION">질문·답변</option><option value="PET_SHOWCASE">반려동물 자랑</option><option value="PRODUCT_REVIEW">용품 후기</option></select></label>;
}
