import { type FormEvent, useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { adminModerationApi } from "../../api/admin";
import { ApiError, communityApi, guestApi, publicationApi, type Bookmark, type FeedPage, type Relationship, type Publication, type Reaction } from "../../api/client";
import { askEraseReason, askHideReason, OPEN_REPORT } from "../../utils/hideReason";
import { useAuth } from "../../auth/AuthContext";
import { formatDateTimeLong } from "../../utils/date";
import { canStillEdit } from "../../utils/editWindow";
import { setDynamicSeo } from "../../utils/seo";
import BoardSidebar from "../../components/BoardSidebar";
import { useCurrentBoard } from "../../components/BoardNav";
import { PostRows, SectionHeading } from "../../components/PostRows";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { PasswordInput } from "../../components/Fields";
import StyledText from "../../components/StyledText";
import type { StyledBody } from "../../utils/bodyStyles";
import { PostText, tooLong } from "./PostFields";
import { animalBoardPath, animalLabel, isReview, publicationAnimal, reviewPath, TYPE_LABELS, TYPE_LEAD } from "../community/boards";
import { PublicationAttachments } from "./components/PublicationAttachments";
import { PublicationComments } from "./components/PublicationComments";
import { ReportForm } from "../../components/ReportForm";
import { usePublicationComments } from "./usePublicationComments";
import { postingError } from "../../utils/postingError";

const BOARD_PATHS: Record<Publication["type"], string> = {
  FREE_BOARD: "",
  QA_QUESTION: "/questions",
  PET_SHOWCASE: "/showcase",
  PRODUCT_REVIEW: "/product-reviews",
  FOOD_REVIEW: "/product-reviews",
  PLACE_REVIEW: "/product-reviews",
  GROOMING_REVIEW: "/product-reviews",
};

function publicationBoard(publication: Publication) {
  const animal = publicationAnimal(publication);
  const type = TYPE_LABELS[publication.type];
  return animal
    ? { label: `${animalLabel(animal)} ${type}`, path: `${animalBoardPath(animal)}${BOARD_PATHS[publication.type]}` }
    : { label: type, path: isReview(publication.type) ? reviewPath(publication.type) : `/?type=${publication.type}` };
}

/** The board the post came from, so that a reader can pick the next post without going back. */
function SameBoardPosts({ publication }: { publication: Publication }) {
  const animal = publicationAnimal(publication);
  const { data } = useAbortableRequest<FeedPage>((signal) => communityApi.feed(animal?.toLowerCase() ?? "all", "all", { limit: 10, signal }), [animal, publication.id]);
  if (!data?.items.length) return null;
  const title = animal ? `${animalLabel(animal)} 게시판` : "동물 게시판";
  return (
    <section>
      <SectionHeading title={title} href={animal ? animalBoardPath(animal) : "/animals/all"} more="목록" />
      <PostRows items={data.items} currentId={publication.id} label={`${title} 글 목록`} lead={animal ? TYPE_LEAD : undefined} />
    </section>
  );
}

function guestMutationError(requestError: unknown, fallback: string) {
  const status = requestError instanceof ApiError ? requestError.status : null;
  if (status === 401) return "글 관리 비밀번호가 일치하지 않습니다.";
  if (status === 429) return "비밀번호를 너무 여러 번 확인했습니다. 한 시간 뒤에 다시 시도해 주세요.";
  if (status === 409) return "다른 곳에서 게시글이 변경되었습니다.";
  return postingError(requestError, fallback);
}

const GUEST_PASSWORD_NEEDED = "글을 쓸 때 정한 관리 비밀번호를 8자 이상 넣어 주세요.";

export default function PublicationDetailPage() {
  const { publicationId = "" } = useParams();
  const navigate = useNavigate();
  const location = useLocation();
  const { member: authMember, status: authStatus } = useAuth();
  const guestView = location.pathname.endsWith("/guest");
  const viewerId = authMember?.id ?? null;
  const viewerRole = authMember?.role ?? null;
  const commentList = usePublicationComments({ id: publicationId, path: `/posts/${publicationId}` });
  const [publication, setPublication] = useState<Publication | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [mutationError, setMutationError] = useState<string | null>(null);
  const [guestManagePassword, setGuestManagePassword] = useState("");
  const [guestMode, setGuestMode] = useState<"edit" | "delete" | null>(null);
  const [guestTitle, setGuestTitle] = useState("");
  const [guestText, setGuestText] = useState<StyledBody>({ body: "", styles: [] });
  const [reaction, setReaction] = useState<Reaction>({ active: false, count: 0 });
  const [reactionLoading, setReactionLoading] = useState(true);
  const [reactionSubmitting, setReactionSubmitting] = useState(false);
  const [bookmark, setBookmark] = useState<Bookmark>({ active: false });
  const [bookmarkLoading, setBookmarkLoading] = useState(true);
  const [bookmarkSubmitting, setBookmarkSubmitting] = useState(false);
  const [relationship, setRelationship] = useState<Relationship>({ following: false, blocking: false });
  const [relationshipSubmitting, setRelationshipSubmitting] = useState(false);
  const [shareSubmitting, setShareSubmitting] = useState(false);
  const [viewCount, setViewCount] = useState<number | null>(null);
  const [reportOpen, setReportOpen] = useState(false);

  useEffect(() => {
    if (publication) {
      setDynamicSeo({
        title: publication.title,
        description: publication.body,
        canonicalPath: `/posts/${publication.id}`,
        type: "article",
        datePublished: publication.createdAt,
        dateModified: publication.updatedAt,
      });
    } else if (error) {
      setDynamicSeo({ title: "페이지를 찾을 수 없습니다", description: error, canonicalPath: `/posts/${publicationId}`, indexable: false });
    }
  }, [error, publication, publicationId]);

  useEffect(() => {
    const controller = new AbortController();
    setPublication(null);
    setError(null);
    setGuestMode(null);
    setReaction({ active: false, count: 0 });
    setReactionLoading(true);
    setRelationship({ following: false, blocking: false });
    publicationApi
      .detail(publicationId, controller.signal)
      .then((nextPublication) => {
        setPublication(nextPublication);
        setGuestTitle(nextPublication.title);
        setGuestText({ body: nextPublication.body, styles: nextPublication.bodyStyles ?? [] });
      })
      .catch((requestError: unknown) => {
        if (requestError instanceof DOMException && requestError.name === "AbortError") return;
        setError(
          requestError && typeof requestError === "object" && "status" in requestError && requestError.status === 404
            ? "존재하지 않거나 삭제된 게시글입니다."
            : "게시글을 불러오지 못했습니다.",
        );
      });
    publicationApi
      .reaction(publicationId, controller.signal)
      .then(setReaction)
      .catch(() => undefined)
      .finally(() => {
        if (!controller.signal.aborted) setReactionLoading(false);
      });
    return () => controller.abort();
  }, [publicationId]);

  useEffect(() => {
    setBookmark({ active: false });
    setBookmarkLoading(true);
    if (!viewerId || viewerRole !== "MEMBER") return;
    const controller = new AbortController();
    publicationApi
      .bookmark(publicationId, controller.signal)
      .then(setBookmark)
      .catch(() => undefined)
      .finally(() => {
        if (!controller.signal.aborted) setBookmarkLoading(false);
      });
    return () => controller.abort();
  }, [publicationId, viewerId, viewerRole]);

  useEffect(() => {
    if (!publication) return;
    const timer = window.setTimeout(() => {
      void publicationApi.view(publication.id).then((result) => setViewCount(result.viewCount)).catch(() => undefined);
    }, 240);
    return () => window.clearTimeout(timer);
  }, [publication?.id]);

  useEffect(() => {
    if (!publication?.authorId || viewerRole !== "MEMBER" || viewerId === publication.authorId) return;
    const controller = new AbortController();
    publicationApi
      .relationship(publication.authorId, controller.signal)
      .then(setRelationship)
      .catch((requestError: unknown) => {
        if (requestError instanceof DOMException && requestError.name === "AbortError") return;
      });
    return () => controller.abort();
  }, [publication?.authorId, viewerId, viewerRole]);

  const animal = publication ? publicationAnimal(publication) : null;
  useCurrentBoard(animal ? animalBoardPath(animal) : publication && isReview(publication.type) ? reviewPath(publication.type) : null);

  const memberViewer = viewerRole === "MEMBER";
  const moderatorViewer = viewerRole === "MODERATOR";
  async function setPublicationReaction() {
    if (!publication || reactionSubmitting) return;
    setReactionSubmitting(true);
    setMutationError(null);
    try {
      const next = await publicationApi.setReaction(publication.id, !reaction.active);
      setReaction(next);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(`/login?next=/posts/${publication.id}`, { replace: true });
      } else setMutationError("추천을 바꾸지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setReactionSubmitting(false);
    }
  }

  async function setPublicationBookmark() {
    if (!publication || bookmarkSubmitting) return;
    setBookmarkSubmitting(true);
    setMutationError(null);
    try {
      const next = await publicationApi.setBookmark(publication.id, !bookmark.active);
      setBookmark(next);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(`/login?next=/posts/${publication.id}`, { replace: true });
      } else setMutationError("저장 상태를 바꾸지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setBookmarkSubmitting(false);
    }
  }

  async function setPublicationRelationship(next: "following" | "blocking") {
    if (!publication?.authorId || relationshipSubmitting || viewerId === publication.authorId) return;
    setRelationshipSubmitting(true);
    const following = next === "following" ? !relationship.following : relationship.following;
    const blocking = next === "blocking" ? !relationship.blocking : relationship.blocking;
    setMutationError(null);
    try {
      setRelationship(await publicationApi.setRelationship(publication.authorId, following, blocking));
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(`/login?next=/posts/${publication.id}`, { replace: true });
      } else setMutationError("팔로우나 차단을 바꾸지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setRelationshipSubmitting(false);
    }
  }

  async function deletePublication() {
    if (!publication || !window.confirm("이 게시글을 삭제할까요? 90일 안에는 내 글의 \"지운 글\"에서 되돌릴 수 있습니다.")) {
      return;
    }
    setDeleting(true);
    setMutationError(null);
    try {
      await publicationApi.delete(publication.id, publication.version);
      navigate("/my-posts", { replace: true });
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 409) {
        setMutationError("게시글 변경됨 · 새로고침 필요");
      } else if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(`/login?next=/posts/${publication.id}`, { replace: true });
      } else {
        setMutationError("게시글을 삭제하지 못했습니다.");
      }
    } finally {
      setDeleting(false);
    }
  }

  /** Hides the post from everyone, or erases it for good. The moderation log names who did it. */
  async function removeAsModerator(erase: boolean) {
    const reason = publication && (erase ? askEraseReason("글을") : askHideReason("글을"));
    if (!publication || !reason) return;
    setDeleting(true);
    setMutationError(null);
    try {
      if (erase) await adminModerationApi.erase("PUBLICATION", publication.id, reason);
      else await adminModerationApi.setPublicationVisibility(publication.id, false, reason);
      navigate(publicationBoard(publication).path, { replace: true });
    } catch (requestError) {
      const status = requestError instanceof ApiError ? requestError.status : null;
      if (status === 401) navigate(`/login?next=/posts/${publication.id}`, { replace: true });
      // A moderator who has not entered the code of the second sign-in step.
      else if (status === 403) navigate(`/admin/mfa?next=/posts/${publication.id}`);
      else setMutationError(requestError instanceof ApiError && requestError.problem.code === "OPEN_REPORT" ? OPEN_REPORT : erase ? "글을 삭제하지 못했습니다." : "글을 숨기지 못했습니다.");
    } finally {
      setDeleting(false);
    }
  }

  async function updateGuestPublication(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!publication) return;
    if (guestManagePassword.length < 8) { setMutationError(GUEST_PASSWORD_NEEDED); return; }
    const long = tooLong(guestText);
    if (long) { setMutationError(long); return; }
    if (!guestTitle.trim() || !guestText.body.trim()) { setMutationError("제목과 본문을 모두 적어 주세요."); return; }
    try {
      const updated = await guestApi.updatePublication(publication.id, {
        password: guestManagePassword, title: guestTitle.trim(), body: guestText.body, bodyStyles: guestText.styles, version: publication.version,
      });
      setPublication((current) => current ? { ...current, title: updated.title, body: updated.body, bodyStyles: updated.bodyStyles, version: updated.version } : current);
      setGuestMode(null);
      setMutationError("비회원 게시글을 수정했습니다.");
    } catch (requestError) {
      setMutationError(guestMutationError(requestError, "비회원 게시글을 수정하지 못했습니다."));
    }
  }

  function openGuestMode(mode: "edit" | "delete") {
    setMutationError(null);
    setGuestMode((current) => current === mode ? null : mode);
  }

  async function deleteGuestPublication(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (guestManagePassword.length < 8) { setMutationError(GUEST_PASSWORD_NEEDED); return; }
    if (!publication || !window.confirm("비회원 게시글을 삭제할까요?")) return;
    try {
      await guestApi.deletePublication(publication.id, { password: guestManagePassword, version: publication.version });
      navigate(publicationBoard(publication).path, { replace: true });
    } catch (requestError) {
      setMutationError(guestMutationError(requestError, "비회원 게시글을 삭제하지 못했습니다."));
    }
  }

  async function sharePublication() {
    if (!publication || shareSubmitting) return;
    setShareSubmitting(true);
    try {
      const result = await publicationApi.share(publication.id);
      const shareUrl = `${window.location.origin}${result.path}`;
      if (navigator.share) {
        await navigator.share({ title: publication.title, url: shareUrl });
      } else if (navigator.clipboard) {
        await navigator.clipboard.writeText(shareUrl);
        setMutationError("게시글 링크를 클립보드에 복사했습니다.");
      }
    } catch (requestError) {
      if (!(requestError instanceof DOMException && requestError.name === "AbortError")) {
        setMutationError("게시글 링크를 공유하지 못했습니다.");
      }
    } finally {
      setShareSubmitting(false);
    }
  }

  if (error) {
    return (
      <main className="page page-state">
        <h1>글을 열 수 없습니다</h1>
        <p role="alert">{error}</p>
        <div className="post-actions post-actions-start"><Link className="button button-soft" to="/?view=latest">최신글 보기</Link></div>
      </main>
    );
  }

  if (!publication) {
    return (
      <main className="page"><p className="list-state" role="status">게시글을 불러오는 중...</p></main>
    );
  }

  const board = publicationBoard(publication);
  const guestPost = !publication.authorId;
  return (
    <main className="page board-layout">
      <div className="board-main">
      <article className="post">
        <header className="post-header">
          <Link className="post-board" to={board.path}>{board.label}</Link>
          <h1>{publication.title}</h1>
          <p className="post-meta">
            {publication.authorNickname === "탈퇴한 회원" ? <strong>탈퇴한 회원</strong> : publication.authorId
              ? <Link to={`/members/${publication.authorId}`}><strong>{publication.authorNickname ?? "회원"}</strong></Link>
              : <strong>비회원</strong>}
            <time dateTime={publication.createdAt}>{formatDateTimeLong(publication.createdAt)}</time>
            {viewCount !== null ? <span>조회 {viewCount.toLocaleString("ko-KR")}</span> : null}
            <span>댓글 {commentList.comments.length}{commentList.nextCursor ? "+" : ""}</span>
          </p>
        </header>
        {guestMode === "edit" ? (
          <form className="board-form guest-edit" noValidate onSubmit={updateGuestPublication}>
            <PostText title={guestTitle} {...guestText} onChange={({ title, ...text }) => { if (title !== undefined) setGuestTitle(title); else setGuestText((current) => ({ ...current, ...text })); }} />
            <PasswordInput label="관리 비밀번호" minLength={8} value={guestManagePassword} onChange={(event) => setGuestManagePassword(event.target.value)} />
            <button className="button button-primary" type="submit">수정 저장</button>
          </form>
        ) : <div className="post-body"><StyledText body={publication.body} styles={publication.bodyStyles} /></div>}
        <PublicationAttachments id={publication.id} removeHref={memberViewer && viewerId === publication.authorId && !canStillEdit(publication.createdAt) ? `/posts/${publication.id}/edit` : undefined} />
        <div className="post-actions" role="group" aria-label="게시글 반응">
          {memberViewer ? (
            <button
              className="button like-button"
              type="button"
              aria-label={reaction.active ? "추천 취소" : "추천"}
              aria-pressed={reaction.active}
              disabled={reactionLoading || reactionSubmitting}
              onClick={setPublicationReaction}
            >
              추천 {reaction.count}
            </button>
          ) : moderatorViewer ? (
            <span className="button like-button" aria-label="추천 수">추천 {reaction.count}</span>
          ) : (
            <Link className="button like-button" to={`/login?next=/posts/${publication.id}`}>추천 {reaction.count}</Link>
          )}
          {memberViewer ? (
            <button
              className="button button-soft"
              type="button"
              aria-label={bookmark.active ? "저장 취소" : "저장"}
              aria-pressed={bookmark.active}
              disabled={bookmarkLoading || bookmarkSubmitting}
              onClick={setPublicationBookmark}
            >
              {bookmark.active ? "저장됨" : "저장"}
            </button>
          ) : moderatorViewer ? null : (
            <Link className="button button-soft" to={`/login?next=/posts/${publication.id}`}>저장</Link>
          )}
          <button className="button button-soft" type="button" disabled={shareSubmitting} onClick={sharePublication}>
            {shareSubmitting ? "공유 중..." : "공유"}
          </button>
        </div>
        <div className="post-tools">
          {memberViewer && publication.authorId && viewerId !== publication.authorId ? (
            <>
              <button
                type="button"
                aria-label={relationship.following ? "팔로우 취소" : "팔로우"}
                aria-pressed={relationship.following}
                disabled={relationshipSubmitting}
                onClick={() => setPublicationRelationship("following")}
              >
                {relationship.following ? "팔로잉" : "글쓴이 팔로우"}
              </button>
              <button
                type="button"
                aria-label={relationship.blocking ? "차단 해제" : "차단"}
                aria-pressed={relationship.blocking}
                disabled={relationshipSubmitting}
                onClick={() => setPublicationRelationship("blocking")}
              >
                {relationship.blocking ? "차단 해제" : "글쓴이 차단"}
              </button>
            </>
          ) : null}
          {(memberViewer && viewerId !== publication.authorId) || (authStatus === "anonymous" && !guestView) ? <button type="button" aria-expanded={reportOpen} onClick={() => setReportOpen((current) => !current)}>신고</button> : null}
          {memberViewer && viewerId === publication.authorId ? (
            <>
              {canStillEdit(publication.createdAt) ? <Link to={`/posts/${publication.id}/edit`}>수정</Link> : null}
              <button className="danger" type="button" disabled={deleting} onClick={deletePublication}>{deleting ? "삭제 중..." : "삭제"}</button>
            </>
          ) : null}
          {moderatorViewer ? <><button className="danger" type="button" disabled={deleting} onClick={() => void removeAsModerator(false)}>{deleting ? "처리 중..." : "숨기기"}</button><button className="danger" type="button" disabled={deleting} onClick={() => void removeAsModerator(true)}>삭제</button></> : null}
          {guestPost && !moderatorViewer ? (
            <>
              {canStillEdit(publication.createdAt) ? <button type="button" aria-expanded={guestMode === "edit"} onClick={() => openGuestMode("edit")}>{guestMode === "edit" ? "수정 취소" : "비회원 수정"}</button> : null}
              <button className="danger" type="button" aria-expanded={guestMode === "delete"} onClick={() => openGuestMode("delete")}>비회원 삭제</button>
            </>
          ) : null}
        </div>
        {guestMode === "delete" ? (
          <form className="form-box board-form" noValidate onSubmit={(event) => void deleteGuestPublication(event)}>
            <PasswordInput label="관리 비밀번호" autoFocus value={guestManagePassword} onChange={(event) => setGuestManagePassword(event.target.value)} />
            <div className="form-buttons"><button className="button button-soft" type="button" onClick={() => setGuestMode(null)}>취소</button><button className="button button-primary" type="submit">삭제</button></div>
          </form>
        ) : null}
        {mutationError ? <p className="action-notice" role="alert">{mutationError}</p> : null}
        {reportOpen ? (
          <ReportForm
            heading={<h2>글 신고</h2>}
            targetType="PUBLICATION"
            targetId={publication.id}
            targetName="게시글"
            onMessage={setMutationError}
            onClose={() => setReportOpen(false)}
          />
        ) : null}
      </article>
      <PublicationComments target={{ id: publication.id, path: `/posts/${publication.id}`, authorId: publication.authorId }} list={commentList} />
      <SameBoardPosts publication={publication} />
      </div>
      <BoardSidebar />
      <nav className="post-bar" aria-label="이 글에서 바로 가기">
        <Link to={board.path}>목록</Link>
        {moderatorViewer ? null : memberViewer
          ? <button type="button" aria-label="이 글 추천" aria-pressed={reaction.active} disabled={reactionLoading || reactionSubmitting} onClick={setPublicationReaction}>추천 {reaction.count}</button>
          : <Link to={`/login?next=/posts/${publication.id}`} aria-label="로그인하고 추천">추천 {reaction.count}</Link>}
        <button type="button" aria-label="댓글로 가기" onClick={() => document.getElementById("comments")?.scrollIntoView()}>댓글 {commentList.comments.length}{commentList.nextCursor ? "+" : ""}</button>
      </nav>
    </main>
  );
}
