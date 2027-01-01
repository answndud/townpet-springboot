import { FormEvent, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { ApiError, guestApi, postingRulesApi, type PostingSwitches } from "../../api/client";
import FormPage, { BoardForm } from "../../components/FormPage";
import PageState from "../../components/PageState";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { EDIT_LIMIT } from "../../utils/editWindow";
import { missingField } from "../../utils/missingField";
import { postingError, WRITING_OFF } from "../../utils/postingError";
import { useDraft } from "../../hooks/useDraft";
import AnimalCommunitySelector, { initialAnimalCommunityCodes } from "../member/AnimalCommunitySelector";
import BoardTypeField, { boardInput, initialBoardType } from "./BoardTypeField";

export default function GuestPublicationCreatePage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [type, setType] = useState(() => initialBoardType(searchParams));
  const [animalCommunityCodes, setAnimalCommunityCodes] = useState(() => initialAnimalCommunityCodes(searchParams));
  const [password, setPassword] = useState("");
  const [text, setText, clearDraft] = useDraft("post", { title: "", body: "" });
  const { title, body } = text;
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const { data: writing } = useAbortableRequest<PostingSwitches>((signal) => postingRulesApi.get(signal), []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;
    const missing = missingField(event.currentTarget);
    if (missing) { setError(missing); return; }
    setSubmitting(true);
    setError(null);
    try {
      const publication = await guestApi.createPublication({ password, title: title.trim(), body: body.trim(), ...boardInput(type, animalCommunityCodes) });
      clearDraft();
      navigate(`/posts/${publication.id}/guest`);
    } catch (requestError) {
      const status = requestError instanceof ApiError ? requestError.status : null;
      if (status === 400) setError(postingError(requestError, "비밀번호는 8자 이상이어야 하고, 제목과 본문을 모두 적어야 합니다."));
      else if (status === 429) setError("글을 너무 자주 썼습니다. 잠시 후 다시 시도해 주세요.");
      else setError(postingError(requestError, "글을 등록하지 못했습니다. 잠시 후 다시 시도해 주세요."));
    } finally {
      setSubmitting(false);
    }
  }

  const loginPath = `/login?next=${encodeURIComponent(`/posts/new${searchParams.size ? `?${searchParams}` : ""}`)}`;
  if (writing?.posts === false && writing.memberWriting === false) return <PageState title="비회원 글쓰기" message={WRITING_OFF} />;
  if (writing?.posts === false) return <PageState message="지금은 비회원 글을 받지 않습니다. 로그인하면 글을 쓸 수 있습니다."><Link className="button button-primary" to={loginPath}>로그인</Link></PageState>;

  return (
    <FormPage title="비회원 글쓰기" note={<>누구나 볼 수 있는 글입니다. 전화번호나 집 주소는 적지 마세요. {EDIT_LIMIT} <Link to={loginPath}>로그인하고 쓰기</Link>를 누르면 쓰던 내용 그대로 이어서 쓰고 사진도 올릴 수 있습니다.</>}>
      <BoardForm onSubmit={submit} noValidate error={error} cancelHref="/" submitLabel="비회원으로 등록" pendingLabel="등록 중..." pending={submitting}>
        <BoardTypeField value={type} onChange={setType} />
        <AnimalCommunitySelector value={animalCommunityCodes} onChange={setAnimalCommunityCodes} />
        <label>제목<input required maxLength={120} value={title} onChange={(event) => setText({ ...text, title: event.target.value })} /></label>
        <label>본문<textarea required rows={12} maxLength={20000} value={body} onChange={(event) => setText({ ...text, body: event.target.value })} /></label>
        <label>글 관리 비밀번호<input required aria-label="글 관리 비밀번호" type="password" minLength={8} maxLength={72} value={password} onChange={(event) => setPassword(event.target.value)} autoComplete="new-password" /><span className="field-help">8자 이상. 나중에 글을 고치거나 지울 때 필요합니다.</span></label>
      </BoardForm>
    </FormPage>
  );
}
