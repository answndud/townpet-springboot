import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import {
  ApiError,
  publicationApi,
  type Member,
  type Publication,
} from "../../api/client";
import { BoardForm, MemberFormPage } from "../../components/FormPage";
import PhotoField, { PhotoError, usePhotos } from "../../components/PhotoField";
import PageState from "../../components/PageState";
import AnimalCommunitySelector from "../member/AnimalCommunitySelector";
import { useAuth } from "../../auth/AuthContext";
import { canStillEdit, EDIT_CLOSED } from "../../utils/editWindow";
import { missingField } from "../../utils/missingField";
import { postingError } from "../../utils/postingError";

const TITLE_MAX_LENGTH = 120;
const BODY_MAX_LENGTH = 20_000;

export default function PublicationEditPage() {
  const { publicationId = "" } = useParams();
  const navigate = useNavigate();
  const { member: authMember } = useAuth();
  const [member, setMember] = useState<Member | null>(null);
  const [publication, setPublication] = useState<Publication | null>(null);
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [publicationType, setPublicationType] = useState<Publication["type"]>("FREE_BOARD");
  const [animalCommunityCodes, setAnimalCommunityCodes] = useState<string[]>([]);
  const photos = usePhotos({ id: publicationId });
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    let active = true;

    if (!authMember) return () => controller.abort();

    Promise.all([
      publicationApi.detail(publicationId, controller.signal),
    ])
      .then(([currentPublication]) => {
        if (!active) return;
        if (authMember.id !== currentPublication.authorId) {
          setError("작성자만 이 게시글을 수정할 수 있습니다.");
          return;
        }
        if (!canStillEdit(currentPublication.createdAt)) {
          setError(EDIT_CLOSED);
          return;
        }
        setMember(authMember);
        setPublication(currentPublication);
        setTitle(currentPublication.title);
        setBody(currentPublication.body);
        setPublicationType(currentPublication.type);
        setAnimalCommunityCodes(
          currentPublication.animalCommunityCodes
          ?? (currentPublication.animalInterestCode ? [currentPublication.animalInterestCode] : []),
        );
      })
      .catch((requestError: unknown) => {
        if (!active || (requestError instanceof DOMException && requestError.name === "AbortError")) {
          return;
        }
        if (requestError instanceof ApiError && requestError.status === 401) {
          navigate(`/login?next=/posts/${publicationId}/edit`, { replace: true });
        } else if (requestError instanceof ApiError && requestError.status === 404) {
          setError("존재하지 않거나 삭제된 게시글입니다.");
        } else {
          setError("게시글 수정 정보를 불러오지 못했습니다.");
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
      controller.abort();
    };
  }, [authMember, navigate, publicationId]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting || !publication) return;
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

  if (loading) return <PageState loading message="게시글 수정 정보를 불러오는 중..." />;
  if (!publication || !member) return <PageState title="게시글을 수정할 수 없습니다" message={error ?? undefined}><Link className="button button-soft" to={`/posts/${publicationId}`}>게시글로 돌아가기</Link></PageState>;

  return (
    <MemberFormPage title="게시글 수정" note="누구나 볼 수 있는 글입니다. 전화번호나 집 주소는 적지 마세요.">
      <BoardForm onSubmit={submit} noValidate error={error} cancelHref={`/posts/${publication.id}`} submitLabel="변경 사항 저장" pendingLabel="저장 중..." pending={submitting}>
        <label>분류<select value={publicationType} onChange={(event) => setPublicationType(event.target.value as Publication["type"])}><option value="FREE_BOARD">자유게시판</option><option value="QA_QUESTION">질문·답변</option><option value="PET_SHOWCASE">반려동물 자랑</option><option value="PRODUCT_REVIEW">용품 후기</option></select></label>
        <AnimalCommunitySelector value={animalCommunityCodes} onChange={setAnimalCommunityCodes} />
        <label>제목<input required aria-label="제목" maxLength={TITLE_MAX_LENGTH} value={title} onChange={(event) => setTitle(event.target.value)} /><span className="field-help">{title.length}/{TITLE_MAX_LENGTH}</span></label>
        <label>본문<textarea required aria-label="본문" rows={12} maxLength={BODY_MAX_LENGTH} value={body} onChange={(event) => setBody(event.target.value)} /><span className="field-help">{body.length.toLocaleString()}/{BODY_MAX_LENGTH.toLocaleString()}</span></label>
        <PhotoField photos={photos} documents />
      </BoardForm>
    </MemberFormPage>
  );
}
