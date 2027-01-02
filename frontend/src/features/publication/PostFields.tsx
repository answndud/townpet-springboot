import { useNavigate } from "react-router-dom";
import type { BodyStyle, Publication } from "../../api/client";
import BodyEditor from "../../components/BodyEditor";
import { ChoiceField } from "../../components/Fields";
import { draftName, useDraft } from "../../hooks/useDraft";
import { MAX_STYLES } from "../../utils/bodyStyles";
import { missingField } from "../../utils/missingField";
import { isReview, REVIEW_KINDS } from "../community/boards";
import AnimalCommunitySelector, { initialAnimalCommunityCodes } from "../member/AnimalCommunitySelector";

export type BoardType = Publication["type"];
/** "REVIEW" is a review whose kind is still to be chosen. */
export type PostType = BoardType | "REVIEW";

/** The reviews written like any post; the one of a hospital has a form of its own. */
const POST_REVIEW_KINDS = REVIEW_KINDS.flatMap((kind) => kind.type === "HOSPITAL_REVIEW" ? [] : [kind]);

/** The board a "?board=" address asks for. */
export function initialBoardType(searchParams: URLSearchParams): PostType {
  const board = searchParams.get("board");
  const kind = POST_REVIEW_KINDS.find(({ code }) => board === `${code}-reviews`);
  return board === "questions" ? "QA_QUESTION" : board === "showcase" ? "PET_SHOWCASE" : board === "reviews" ? "REVIEW" : kind?.type ?? "FREE_BOARD";
}

/** The fields of a post with its boards. A new post starts on the boards its address asks for. */
export function usePostDraft(searchParams: URLSearchParams, item?: Publication) {
  const [form, setForm, clear] = useDraft(draftName("post", item), item
    ? { title: item.title, body: item.body, styles: JSON.stringify(item.bodyStyles ?? []), type: item.type as string, animals: (item.animalCommunityCodes ?? (item.animalInterestCode ? [item.animalInterestCode] : [])).join() }
    : { title: searchParams.get("breed") ? `${searchParams.get("breed")} ` : "", body: "", styles: "[]", type: initialBoardType(searchParams) as string, animals: initialAnimalCommunityCodes(searchParams).join() }, ["type", "animals"]);
  const values = { title: form.title, body: form.body, styles: JSON.parse(form.styles) as BodyStyle[], type: form.type as PostType, animals: form.animals ? form.animals.split(",") : [] };
  function change(changes: Partial<typeof values>) {
    const next = { ...values, ...changes };
    setForm({ ...next, styles: JSON.stringify(next.styles), animals: next.animals.join() });
  }
  return [values, change, clear] as const;
}

export const POST_NOTE = "전화번호나 집 주소는 적지 마세요.";

/** A breed board is a search for the name of the breed, so a post without the name would not be on it. */
export function breedNote(searchParams: URLSearchParams) {
  const breed = searchParams.get("breed");
  return breed ? ` 제목이나 내용에 "${breed}"라는 말이 있어야 품종 게시판에 보입니다.` : "";
}

/** What the server needs to put a new post on its boards; a plain free-board post needs nothing. */
export function boardInput(type: PostType, animalCommunityCodes: string[]) {
  return {
    ...(type !== "FREE_BOARD" && type !== "REVIEW" ? { type } : {}),
    ...(animalCommunityCodes.length ? { animalInterestCode: animalCommunityCodes[0], animalCommunityCodes } : {}),
  };
}

const BOARD_TYPES = [["FREE_BOARD", "자유"], ["QA_QUESTION", "질문"], ["PET_SHOWCASE", "자랑"], ["REVIEW", "리뷰"]] as const;
export const TITLE_MAX_LENGTH = 120;
const BODY_MAX_LENGTH = 20_000;

/** What keeps a post from being saved, if anything. */
export function postProblem(form: HTMLFormElement, values: { type: PostType; body: string; styles: BodyStyle[] }) {
  return values.type === "REVIEW" ? "무엇을 리뷰하는지 리뷰 종류를 골라 주세요." : missingField(form) ?? tooLong(values);
}

/** What keeps a text from being saved, apart from an empty field. */
export function tooLong({ body, styles }: { body: string; styles: BodyStyle[] }) {
  if (body.length > BODY_MAX_LENGTH) return `본문은 ${BODY_MAX_LENGTH.toLocaleString()}자까지 쓸 수 있습니다.`;
  return styles.length > MAX_STYLES ? "글자 모양을 너무 자주 바꿨습니다. 서식을 조금 지워 주세요." : null;
}

export function PostText({ title, body, styles, onChange }: { title: string; body: string; styles: BodyStyle[]; onChange: (changes: { title?: string; body?: string; styles?: BodyStyle[] }) => void }) {
  return (
    <div className="post-text">
      <div className="post-title-field"><input required aria-label="제목" placeholder="제목" maxLength={TITLE_MAX_LENGTH} value={title} onChange={(event) => onChange({ title: event.target.value })} /><span>{title.length}/{TITLE_MAX_LENGTH}</span></div>
      <BodyEditor label="본문" placeholder="내용을 입력하세요" maxLength={BODY_MAX_LENGTH} body={body} styles={styles} onChange={onChange} />
    </div>
  );
}

/** Everything a post consists of but its photos. A new review can still turn into one of a hospital. */
export default function PostFields({ values, editing = false, onChange }: { editing?: boolean; values: { title: string; body: string; styles: BodyStyle[]; type: PostType; animals: string[] }; onChange: (changes: Partial<typeof values>) => void }) {
  const navigate = useNavigate();
  const review = values.type === "REVIEW" || isReview(values.type);
  return <>
    <ChoiceField label="분류" options={BOARD_TYPES} value={review ? "REVIEW" : values.type as Exclude<BoardType, `${string}_REVIEW`>} onChange={(type) => onChange({ type })} />
    {review ? <ChoiceField label="리뷰 종류" options={(editing ? POST_REVIEW_KINDS : REVIEW_KINDS).map(({ type, label }) => [type, label] as const)} value={values.type === "REVIEW" ? "" : values.type as `${string}_REVIEW` & BoardType}
      onChange={(type) => { if (type === "HOSPITAL_REVIEW") navigate("/hospital-reviews/new"); else onChange({ type }); }} /> : null}
    <AnimalCommunitySelector value={values.animals} onChange={(animals) => onChange({ animals })} />
    <PostText title={values.title} body={values.body} styles={values.styles} onChange={onChange} />
  </>;
}
