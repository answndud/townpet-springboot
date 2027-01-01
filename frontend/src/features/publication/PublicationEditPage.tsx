import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { ApiError, publicationApi, type Publication } from "../../api/client";
import { BoardForm, MemberFormPage } from "../../components/FormPage";
import PhotoField, { PhotoError, usePhotos } from "../../components/PhotoField";
import PageState from "../../components/PageState";
import AnimalCommunitySelector from "../member/AnimalCommunitySelector";
import BoardTypeField from "./BoardTypeField";
import { useAuth } from "../../auth/AuthContext";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { canStillEdit } from "../../utils/editWindow";
import { missingField } from "../../utils/missingField";
import { postingError } from "../../utils/postingError";

const TITLE_MAX_LENGTH = 120;
const BODY_MAX_LENGTH = 20_000;

export default function PublicationEditPage() {
  const { publicationId = "" } = useParams();
  const navigate = useNavigate();
  const { member } = useAuth();
  const { data: publication, error } = useAbortableRequest<Publication>((signal) => publicationApi.detail(publicationId, signal), [publicationId]);
  const status = error instanceof ApiError ? error.status : null;
  useEffect(() => {
    if (status === 401) navigate(`/login?next=/posts/${publicationId}/edit`, { replace: true });
  }, [navigate, publicationId, status]);

  const problem = error ? status === 404 ? "존재하지 않거나 삭제된 게시글입니다." : "게시글 수정 정보를 불러오지 못했습니다."
    : publication && member && member.id !== publication.authorId ? "작성자만 이 게시글을 수정할 수 있습니다." : null;
  if (problem) return <PageState title="게시글을 수정할 수 없습니다" message={problem}><Link className="button button-soft" to={`/posts/${publicationId}`}>게시글로 돌아가기</Link></PageState>;
  if (!publication || !member) return <PageState loading message="게시글 수정 정보를 불러오는 중..." />;
  return canStillEdit(publication.createdAt) ? <EditForm publication={publication} /> : <PhotoRemovalForm publication={publication} />;
}

/** The text is closed after seven days, but photos count towards the member's space for as long as they are there. */
function PhotoRemovalForm({ publication }: { publication: Publication }) {
  const navigate = useNavigate();
  const photos = usePhotos({ id: publication.id });
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) return;
    setPending(true); setError(null);
    try { await photos.save({ id: publication.id }); navigate(`/posts/${publication.id}`, { replace: true }); }
    catch (requestError) { setError(requestError instanceof PhotoError ? requestError.message : "사진을 저장하지 못했습니다."); setPending(false); }
  }

  return (
    <MemberFormPage title="사진 빼기" note="쓴 지 7일이 지나 글은 고칠 수 없지만 사진은 뺄 수 있습니다. 뺀 사진은 되돌릴 수 없습니다.">
      <BoardForm onSubmit={submit} error={error} cancelHref={`/posts/${publication.id}`} submitLabel="저장" pendingLabel="저장 중..." pending={pending}>
        <PhotoField photos={photos} documents removeOnly />
      </BoardForm>
    </MemberFormPage>
  );
}

function EditForm({ publication }: { publication: Publication }) {
  const navigate = useNavigate();
  const [title, setTitle] = useState(publication.title);
  const [body, setBody] = useState(publication.body);
  const [publicationType, setPublicationType] = useState(publication.type);
  const [animalCommunityCodes, setAnimalCommunityCodes] = useState<string[]>(
    publication.animalCommunityCodes ?? (publication.animalInterestCode ? [publication.animalInterestCode] : []),
  );
  const photos = usePhotos({ id: publication.id });
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;
    const missing = missingField(event.currentTarget);
    if (missing) { setError(missing); return; }
    setSubmitting(true);
    setError(null);
    try {
      await photos.save({ id: publication.id });
      const edited = await publicationApi.edit(publication.id, {
        title: title.trim(),
        body: body.trim(),
        ...(publicationType !== "FREE_BOARD" ? { type: publicationType } : {}),
        version: publication.version,
        animalInterestCode: animalCommunityCodes[0] ?? null,
        animalCommunityCodes,
      });
      navigate(`/posts/${edited.id}`, { replace: true });
    } catch (requestError) {
      if (requestError instanceof PhotoError) {
        setError(requestError.message);
      } else if (requestError instanceof ApiError && requestError.status === 409) {
        setError("그사이 글이 바뀌었습니다. 새로고침해서 최신 내용을 확인해 주세요.");
      } else if (requestError instanceof ApiError && requestError.problem.code === "PUBLICATION_OWNERSHIP") {
        setError("작성자만 이 게시글을 수정할 수 있습니다.");
      } else if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(`/login?next=/posts/${publication.id}/edit`, { replace: true });
      } else if (requestError instanceof ApiError && requestError.status === 400) {
        setError(postingError(requestError, "제목과 본문을 확인해 주세요."));
      } else {
        setError(postingError(requestError, "게시글을 수정하지 못했습니다."));
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <MemberFormPage title="게시글 수정" note="누구나 볼 수 있는 글입니다. 전화번호나 집 주소는 적지 마세요.">
      <BoardForm onSubmit={submit} noValidate error={error} cancelHref={`/posts/${publication.id}`} submitLabel="변경 사항 저장" pendingLabel="저장 중..." pending={submitting}>
        <BoardTypeField value={publicationType} onChange={setPublicationType} />
        <AnimalCommunitySelector value={animalCommunityCodes} onChange={setAnimalCommunityCodes} />
        <label>제목<input required aria-label="제목" maxLength={TITLE_MAX_LENGTH} value={title} onChange={(event) => setTitle(event.target.value)} /><span className="field-help">{title.length}/{TITLE_MAX_LENGTH}</span></label>
        <label>본문<textarea required aria-label="본문" rows={12} maxLength={BODY_MAX_LENGTH} value={body} onChange={(event) => setBody(event.target.value)} /><span className="field-help">{body.length.toLocaleString()}/{BODY_MAX_LENGTH.toLocaleString()}</span></label>
        <PhotoField photos={photos} documents />
      </BoardForm>
    </MemberFormPage>
  );
}
