import { FormEvent, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { ApiError, guestApi, postingRulesApi, type PostingSwitches } from "../../api/client";
import FormPage, { BoardForm } from "../../components/FormPage";
import { PasswordInput } from "../../components/Fields";
import PageState from "../../components/PageState";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { EDIT_LIMIT } from "../../utils/editWindow";
import { missingField } from "../../utils/missingField";
import { postingError, WRITING_OFF } from "../../utils/postingError";
import PostFields, { boardInput, breedNote, POST_NOTE, usePostDraft, tooLong } from "./PostFields";

export default function GuestPublicationCreatePage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [password, setPassword] = useState("");
  const [values, change, clearDraft] = usePostDraft(searchParams);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const { data: writing } = useAbortableRequest<PostingSwitches>((signal) => postingRulesApi.get(signal), []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;
    const missing = missingField(event.currentTarget) ?? tooLong(values);
    if (missing) { setError(missing); return; }
    const { title, body, styles, type, animals } = values;
    setSubmitting(true);
    setError(null);
    try {
      const publication = await guestApi.createPublication({ password, title: title.trim(), body, ...(styles.length ? { bodyStyles: styles } : {}), ...boardInput(type, animals) });
      clearDraft();
      navigate(`/posts/${publication.id}/guest`, { replace: true });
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
    <FormPage wide title="비회원 글쓰기" note={`${POST_NOTE}${breedNote(searchParams)}`}>
      <BoardForm onSubmit={submit} noValidate error={error} cancelHref="/" submitLabel="비회원으로 등록" pendingLabel="등록 중..." pending={submitting}>
        <PostFields values={values} onChange={change} />
        <PasswordInput label="글 관리 비밀번호" required minLength={8} maxLength={72} value={password} onChange={(event) => setPassword(event.target.value)} autoComplete="new-password" />
        <p className="field-help">8자 이상. 나중에 글을 고치거나 지울 때 필요합니다. {EDIT_LIMIT}</p>
        <p className="field-help"><Link replace to={loginPath}>로그인하고 쓰기</Link>를 누르면 쓰던 내용 그대로 이어서 쓰고 사진도 올릴 수 있습니다.</p>
      </BoardForm>
    </FormPage>
  );
}
