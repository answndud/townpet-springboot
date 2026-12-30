import { FormEvent, useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import {
  ApiError,
  publicationApi,
  mediaApi,
  type Publication,
} from "../../api/client";
import FormPage, { BoardForm } from "../../components/FormPage";
import PageState from "../../components/PageState";
import AnimalCommunitySelector, { initialAnimalCommunityCodes } from "../member/AnimalCommunitySelector";
import { useAuth } from "../../auth/AuthContext";
import { withoutPhotoMetadata } from "../../utils/image";
import { postingError } from "../../utils/postingError";

const TITLE_MAX_LENGTH = 120;
const BODY_MAX_LENGTH = 20_000;

export default function PublicationCreatePage() {
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const { member, status: authStatus } = useAuth();
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const initialBoard = searchParams.get("board") ?? "";
  const boardType: Publication["type"] = initialBoard === "questions" ? "QA_QUESTION" : initialBoard === "showcase" ? "PET_SHOWCASE" : initialBoard === "product-reviews" ? "PRODUCT_REVIEW" : "FREE_BOARD";
  const [publicationType, setPublicationType] = useState<Publication["type"]>(boardType);
  const [animalCommunityCodes, setAnimalCommunityCodes] = useState<string[]>(() => initialAnimalCommunityCodes(searchParams));
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [partialPublicationId, setPartialPublicationId] = useState<string | null>(null);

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
    setPartialPublicationId(null);
    let createdPublicationId: string | null = null;
    try {
      const publication = await publicationApi.create({
        title: title.trim(),
        body: body.trim(),
        ...(publicationType !== "FREE_BOARD" ? { type: publicationType } : {}),
        ...(animalCommunityCodes.length
          ? { animalInterestCode: animalCommunityCodes[0], animalCommunityCodes }
          : {}),
      });
      createdPublicationId = publication.id;
      if (file) {
        const upload = await withoutPhotoMetadata(file);
        const bytes = await upload.arrayBuffer();
        const digest = await crypto.subtle.digest("SHA-256", bytes);
        const checksum = Array.from(new Uint8Array(digest), (item) => item.toString(16).padStart(2, "0")).join("");
        const asset = await mediaApi.create({ checksumSha256: checksum, contentType: upload.type, byteSize: upload.size });
        await mediaApi.uploadPresigned(asset, upload);
        await mediaApi.finalize(asset.id, checksum);
        await mediaApi.attach(asset.id, publication.id);
      }
      navigate(`/posts/${publication.id}`);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(loginPath, { replace: true });
        return;
      }
      setError(
        createdPublicationId
          ? "글은 등록했지만 파일을 붙이지 못했습니다."
          : requestError instanceof ApiError && requestError.status === 400
          ? postingError(requestError, "제목과 본문을 확인해 주세요.")
          : postingError(requestError, "글을 등록하지 못했습니다. 잠시 후 다시 시도해 주세요."),
      );
      if (createdPublicationId) setPartialPublicationId(createdPublicationId);
    } finally {
      setSubmitting(false);
    }
  }

  if (loading) return <PageState loading message="글 작성 정보를 불러오는 중..." />;
  if (error && !member) return <PageState title="글쓰기를 시작하지 못했습니다" message={error}><Link className="button button-soft" to="/">홈으로</Link></PageState>;

  return (
    <FormPage title="새 글 작성" note="누구나 볼 수 있는 글입니다. 전화번호나 집 주소는 적지 마세요.">
      <BoardForm onSubmit={submit} noValidate cancelHref="/" submitLabel="등록" pendingLabel="등록 중..." pending={submitting} disabled={!canSubmit}
        error={error ? <>{error} {partialPublicationId ? <Link to={`/posts/${partialPublicationId}`}>등록된 글 열기</Link> : null}</> : null}>
        <label>분류<select value={publicationType} onChange={(event) => setPublicationType(event.target.value as Publication["type"])}><option value="FREE_BOARD">자유게시판</option><option value="QA_QUESTION">질문·답변</option><option value="PET_SHOWCASE">반려동물 자랑</option><option value="PRODUCT_REVIEW">용품 후기</option></select></label>
        <AnimalCommunitySelector value={animalCommunityCodes} onChange={setAnimalCommunityCodes} />
        <label>제목<input required aria-label="제목" maxLength={TITLE_MAX_LENGTH} value={title} onChange={(event) => setTitle(event.target.value)} /><span className="field-help">{title.length}/{TITLE_MAX_LENGTH}</span></label>
        <label>본문<textarea required aria-label="본문" rows={12} maxLength={BODY_MAX_LENGTH} value={body} onChange={(event) => setBody(event.target.value)} /><span className="field-help">{body.length.toLocaleString()}/{BODY_MAX_LENGTH.toLocaleString()}</span></label>
        <label>첨부 파일 (선택)<input type="file" accept="image/jpeg,image/png,image/gif,application/pdf" onChange={(event) => setFile(event.target.files?.[0] ?? null)} /><span className="field-help">이미지나 PDF 한 개, 10MB까지</span></label>
      </BoardForm>
    </FormPage>
  );
}
