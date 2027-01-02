import { FormEvent, useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import {
  ApiError,
  publicationApi,
} from "../../api/client";
import { BoardForm, MemberFormPage } from "../../components/FormPage";
import PhotoField, { usePhotos } from "../../components/PhotoField";
import PageState from "../../components/PageState";
import PostFields, { boardInput, breedNote, POST_NOTE, usePostDraft, tooLong } from "./PostFields";
import { useAuth } from "../../auth/AuthContext";
import { EDIT_LIMIT } from "../../utils/editWindow";
import { missingField } from "../../utils/missingField";
import { postingError } from "../../utils/postingError";


export default function PublicationCreatePage() {
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const { member, status: authStatus } = useAuth();
  const [values, change, clearDraft] = usePostDraft(searchParams);
  const photos = usePhotos();
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const loading = authStatus === "loading";
  const loginPath = `/login?next=${encodeURIComponent(`${location.pathname}${location.search}`)}`;
  useEffect(() => {
    if (authStatus === "anonymous") navigate(loginPath, { replace: true });
  }, [authStatus, loginPath, navigate]);
  useEffect(() => {
    if (authStatus === "error") setError("로그인 상태를 확인하지 못했습니다.");
  }, [authStatus]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;
    const missing = missingField(event.currentTarget) ?? tooLong(values);
    if (missing) { setError(missing); return; }
    const { title, body, styles, type, animals } = values;
    setSubmitting(true);
    setError(null);
    try {
      const publication = await publicationApi.create({
        title: title.trim(),
        body,
        ...(styles.length ? { bodyStyles: styles } : {}),
        ...boardInput(type, animals),
      });
      clearDraft();
      await photos.finish({ id: publication.id }, `/posts/${publication.id}`);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(loginPath, { replace: true });
        return;
      }
      setError(
        requestError instanceof ApiError && requestError.status === 400
          ? postingError(requestError, "제목과 본문을 확인해 주세요.")
          : postingError(requestError, "글을 등록하지 못했습니다. 잠시 후 다시 시도해 주세요."),
      );
    } finally {
      setSubmitting(false);
    }
  }

  if (loading) return <PageState loading message="글 작성 정보를 불러오는 중..." />;
  if (error && !member) return <PageState title="글쓰기를 시작하지 못했습니다" message={error}><Link className="button button-soft" to="/">홈으로</Link></PageState>;

  return (
    <MemberFormPage wide title="글쓰기" note={`${POST_NOTE}${breedNote(searchParams)}`}>
      <BoardForm onSubmit={submit} noValidate cancelHref="/" submitLabel="등록" pendingLabel="등록 중..." pending={submitting}
        error={error}>
        <PostFields values={values} onChange={change} />
        <PhotoField photos={photos} documents />
        <p className="field-help">{EDIT_LIMIT}</p>
      </BoardForm>
    </MemberFormPage>
  );
}
