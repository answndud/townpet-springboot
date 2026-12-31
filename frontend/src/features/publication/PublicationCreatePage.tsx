import { FormEvent, useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import {
  ApiError,
  publicationApi,
  type Publication,
} from "../../api/client";
import { BoardForm, MemberFormPage } from "../../components/FormPage";
import PhotoField, { usePhotos } from "../../components/PhotoField";
import PageState from "../../components/PageState";
import AnimalCommunitySelector, { initialAnimalCommunityCodes } from "../member/AnimalCommunitySelector";
import { useAuth } from "../../auth/AuthContext";
import { postingError } from "../../utils/postingError";
import { useDraft } from "../../hooks/useDraft";

const TITLE_MAX_LENGTH = 120;
const BODY_MAX_LENGTH = 20_000;

export default function PublicationCreatePage() {
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const { member, status: authStatus } = useAuth();
  const [text, setText, clearDraft] = useDraft("post", { title: "", body: "" });
  const { title, body } = text;
  const photos = usePhotos();
  const initialBoard = searchParams.get("board") ?? "";
  const boardType: Publication["type"] = initialBoard === "questions" ? "QA_QUESTION" : initialBoard === "showcase" ? "PET_SHOWCASE" : initialBoard === "product-reviews" ? "PRODUCT_REVIEW" : "FREE_BOARD";
  const [publicationType, setPublicationType] = useState<Publication["type"]>(boardType);
  const [animalCommunityCodes, setAnimalCommunityCodes] = useState<string[]>(() => initialAnimalCommunityCodes(searchParams));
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

  const canSubmit =
    !submitting &&
    Boolean(title.trim()) &&
    Boolean(body.trim());

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!canSubmit) return;
    setSubmitting(true);
    setError(null);
    try {
      const publication = await publicationApi.create({
        title: title.trim(),
        body: body.trim(),
        ...(publicationType !== "FREE_BOARD" ? { type: publicationType } : {}),
        ...(animalCommunityCodes.length
          ? { animalInterestCode: animalCommunityCodes[0], animalCommunityCodes }
          : {}),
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
    <MemberFormPage title="새 글 작성" note="누구나 볼 수 있는 글입니다. 전화번호나 집 주소는 적지 마세요.">
      <BoardForm onSubmit={submit} noValidate cancelHref="/" submitLabel="등록" pendingLabel="등록 중..." pending={submitting} disabled={!canSubmit}
        error={error}>
        <label>분류<select value={publicationType} onChange={(event) => setPublicationType(event.target.value as Publication["type"])}><option value="FREE_BOARD">자유게시판</option><option value="QA_QUESTION">질문·답변</option><option value="PET_SHOWCASE">반려동물 자랑</option><option value="PRODUCT_REVIEW">용품 후기</option></select></label>
        <AnimalCommunitySelector value={animalCommunityCodes} onChange={setAnimalCommunityCodes} />
        <label>제목<input required aria-label="제목" maxLength={TITLE_MAX_LENGTH} value={title} onChange={(event) => setText({ ...text, title: event.target.value })} /><span className="field-help">{title.length}/{TITLE_MAX_LENGTH}</span></label>
        <label>본문<textarea required aria-label="본문" rows={12} maxLength={BODY_MAX_LENGTH} value={body} onChange={(event) => setText({ ...text, body: event.target.value })} /><span className="field-help">{body.length.toLocaleString()}/{BODY_MAX_LENGTH.toLocaleString()}</span></label>
        <PhotoField photos={photos} documents />
      </BoardForm>
    </MemberFormPage>
  );
}
