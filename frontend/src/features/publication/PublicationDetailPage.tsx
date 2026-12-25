import { type FormEvent, useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import {
  ApiError,
  communityApi,
  guestApi,
  publicationApi,
  trustApi,
  type Comment,
  type Bookmark,
  type FeedPage,
  type Relationship,
  type Publication,
  type Reaction,
  type TrustReportReason,
} from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import { formatDateTimeLong } from "../../utils/date";
import { setDynamicSeo } from "../../utils/seo";
import BoardSidebar from "../../components/BoardSidebar";
import { useCurrentBoard } from "../../components/BoardNav";
import { PostRows, SectionHeading } from "../../components/PostRows";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { animalBoardPath, animalLabel, publicationAnimal, TYPE_LABELS } from "../community/boards";
import { PublicationAttachments } from "./components/PublicationAttachments";
import { PublicationCommentThread } from "./components/PublicationCommentThread";

const BOARD_PATHS: Record<Publication["type"], string> = {
  FREE_BOARD: "",
  QA_QUESTION: "/questions",
  PET_SHOWCASE: "/showcase",
  PRODUCT_REVIEW: "/product-reviews",
};

function publicationBoard(publication: Publication) {
  const animal = publicationAnimal(publication);
  const type = TYPE_LABELS[publication.type];
  return animal
    ? { label: `${animalLabel(animal)} ${type}`, path: `${animalBoardPath(animal)}${BOARD_PATHS[publication.type]}` }
    : { label: type, path: `/?type=${publication.type}` };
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
      <PostRows items={data.items} currentId={publication.id} label={`${title} 글 목록`} />
    </section>
  );
}

function guestMutationError(requestError: unknown, fallback: string) {
  const status = requestError instanceof ApiError ? requestError.status : null;
  if (status === 401) return "글 관리 비밀번호가 일치하지 않습니다.";
  if (status === 429) return "요청 횟수 초과 · 잠시 후 재시도";
  if (status === 409) return "다른 곳에서 게시글이 변경되었습니다.";
  return fallback;
}

export default function PublicationDetailPage() {
  const { publicationId = "" } = useParams();
  const navigate = useNavigate();
  const location = useLocation();
  const { member: authMember, status: authStatus } = useAuth();
  const guestView = location.pathname.endsWith("/guest");
  const viewerId = authMember?.id ?? null;
  const viewerRole = authMember?.role ?? null;
  const [publication, setPublication] = useState<Publication | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [mutationError, setMutationError] = useState<string | null>(null);
  const [comments, setComments] = useState<Comment[]>([]);
  const [commentsLoading, setCommentsLoading] = useState(true);
  const [commentsNextCursor, setCommentsNextCursor] = useState<string | null>(null);
  const [commentsLoadingMore, setCommentsLoadingMore] = useState(false);
  const [commentBody, setCommentBody] = useState("");
  const [guestPassword, setGuestPassword] = useState("");
  const [guestManageComment, setGuestManageComment] = useState<Comment | null>(null);
  const [guestManageMode, setGuestManageMode] = useState<"edit" | "delete" | null>(null);
  const [guestCommentManagePassword, setGuestCommentManagePassword] = useState("");
  const [guestEditBody, setGuestEditBody] = useState("");
  const [guestManagePassword, setGuestManagePassword] = useState("");
  const [guestEditing, setGuestEditing] = useState(false);
  const [guestTitle, setGuestTitle] = useState("");
  const [guestBody, setGuestBody] = useState("");
  const [replyingTo, setReplyingTo] = useState<Comment | null>(null);
  const [commentSubmitting, setCommentSubmitting] = useState(false);
  const [commentError, setCommentError] = useState<string | null>(null);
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
  const [reportReason, setReportReason] = useState<TrustReportReason>("OTHER");
  const [reportDetail, setReportDetail] = useState("");
  const [reportingComment, setReportingComment] = useState<Comment | null>(null);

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
    setComments([]);
    setCommentsNextCursor(null);
    setCommentsLoading(true);
    setCommentError(null);
    setReaction({ active: false, count: 0 });
    setReactionLoading(true);
    setRelationship({ following: false, blocking: false });
    publicationApi
      .detail(publicationId, controller.signal)
      .then((nextPublication) => {
        setPublication(nextPublication);
        setGuestTitle(nextPublication.title);
        setGuestBody(nextPublication.body);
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
      .comments(publicationId, controller.signal)
      .then((result) => {
        setComments(result.items);
        setCommentsNextCursor(result.nextCursor);
      })
      .catch((requestError: unknown) => {
        if (requestError instanceof DOMException && requestError.name === "AbortError") return;
        if (!(requestError instanceof ApiError && requestError.status === 404)) {
          setCommentError("댓글을 불러오지 못했습니다.");
        }
      })
      .finally(() => setCommentsLoading(false));
    publicationApi
      .reaction(publicationId, controller.signal)
      .then(setReaction)
      .catch(() => undefined)
      .finally(() => {
        if (!controller.signal.aborted) setReactionLoading(false);
      });
    return () => controller.abort();
  }, [publicationId]);

  async function loadMoreComments() {
    if (!commentsNextCursor || commentsLoadingMore) return;
    setCommentsLoadingMore(true);
    setCommentError(null);
    try {
      const result = await publicationApi.comments(publicationId, undefined, commentsNextCursor);
      setComments((current) => {
        const known = new Set(current.map((item) => item.id));
        return [...current, ...result.items.filter((item) => !known.has(item.id))];
      });
      setCommentsNextCursor(result.nextCursor);
    } catch {
      setCommentError("댓글을 더 불러오지 못했습니다.");
    } finally {
      setCommentsLoadingMore(false);
    }
  }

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
  useCurrentBoard(animal ? animalBoardPath(animal) : null);

  const memberViewer = viewerRole === "MEMBER";
  const moderatorViewer = viewerRole === "MODERATOR";
  const guestViewer = authStatus === "anonymous";
  async function setPublicationReaction() {
    if (!publication || reactionSubmitting) return;
    setReactionSubmitting(true);
    try {
      const next = await publicationApi.setReaction(publication.id, !reaction.active);
      setReaction(next);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(`/login?next=/posts/${publication.id}`, { replace: true });
      }
    } finally {
      setReactionSubmitting(false);
    }
  }

  async function setPublicationBookmark() {
    if (!publication || bookmarkSubmitting) return;
    setBookmarkSubmitting(true);
    try {
      const next = await publicationApi.setBookmark(publication.id, !bookmark.active);
      setBookmark(next);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(`/login?next=/posts/${publication.id}`, { replace: true });
      }
    } finally {
      setBookmarkSubmitting(false);
    }
  }

  async function setPublicationRelationship(next: "following" | "blocking") {
    if (!publication?.authorId || relationshipSubmitting || viewerId === publication.authorId) return;
    setRelationshipSubmitting(true);
    const following = next === "following" ? !relationship.following : relationship.following;
    const blocking = next === "blocking" ? !relationship.blocking : relationship.blocking;
    try {
      setRelationship(await publicationApi.setRelationship(publication.authorId, following, blocking));
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) {
        navigate(`/login?next=/posts/${publication.id}`, { replace: true });
      }
    } finally {
      setRelationshipSubmitting(false);
    }
  }

  async function createComment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!publication || !commentBody.trim() || commentSubmitting) return;
    setCommentSubmitting(true);
    setCommentError(null);
    try {
      let created: Comment;
      if (guestViewer) {
        created = await guestApi.createComment(publication.id, {
          password: guestPassword,
          body: commentBody.trim(),
          ...(replyingTo ? { parentCommentId: replyingTo.id } : {}),
        });
      } else {
        created = await publicationApi.createComment(publication.id, {
          body: commentBody.trim(),
          ...(replyingTo ? { parentCommentId: replyingTo.id } : {}),
        });
      }
      setComments((current) => [...current, created]);
      setCommentBody("");
      setReplyingTo(null);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401 && !guestViewer) {
        navigate(`/login?next=/posts/${publication.id}#comments`, { replace: true });
      } else if (requestError instanceof ApiError && requestError.status === 401 && guestViewer) {
        setCommentError("비회원 댓글 등록 실패 · 입력값 오류");
      } else if (requestError instanceof ApiError && requestError.status === 400) {
        setCommentError("답글은 1단계까지");
      } else if (requestError instanceof ApiError && requestError.status === 404) {
        setCommentError("댓글 작성 불가 게시글");
      } else {
        setCommentError("댓글을 등록하지 못했습니다.");
      }
    } finally {
      setCommentSubmitting(false);
    }
  }

  async function deleteComment(comment: Comment) {
    if (guestViewer && comment.authorType === "GUEST") {
      setGuestManageComment(comment);
      setGuestManageMode("delete");
      setGuestCommentManagePassword("");
      setCommentError(null);
      return;
    }
    if (!publication || !window.confirm("이 댓글을 삭제할까요?")) return;
    setCommentError(null);
    try {
      await publicationApi.deleteComment(publication.id, comment.id, comment.version);
      setComments((current) => current.filter((item) => item.id !== comment.id));
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 409) {
        setCommentError("댓글 변경됨 · 새로고침 필요");
      } else {
        setCommentError("댓글을 삭제하지 못했습니다.");
      }
    }
  }

  function editGuestComment(comment: Comment) {
    setGuestManageComment(comment);
    setGuestManageMode("edit");
    setGuestCommentManagePassword("");
    setGuestEditBody(comment.body);
    setCommentError(null);
  }

  function cancelGuestCommentManage() {
    setGuestManageComment(null);
    setGuestManageMode(null);
    setGuestCommentManagePassword("");
  }

  async function submitGuestCommentManage(event: FormEvent<HTMLFormElement>, comment: Comment) {
    event.preventDefault();
    if (!publication || !guestManageMode || guestCommentManagePassword.length < 8) return;
    try {
      if (guestManageMode === "delete") {
        await guestApi.deleteComment(publication.id, comment.id, { password: guestCommentManagePassword, version: comment.version });
        setComments((current) => current.filter((item) => item.id !== comment.id));
      } else {
        const updated = await guestApi.editComment(publication.id, comment.id, { password: guestCommentManagePassword, version: comment.version, body: guestEditBody.trim() });
        setComments((current) => current.map((item) => item.id === comment.id ? updated : item));
      }
      cancelGuestCommentManage();
      setCommentError(null);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) setCommentError("댓글 비밀번호가 일치하지 않습니다.");
      else if (requestError instanceof ApiError && requestError.status === 429) setCommentError("비밀번호 확인 횟수 초과 · 잠시 후 재시도");
      else if (requestError instanceof ApiError && requestError.status === 409) setCommentError("댓글 변경됨 · 새로고침 필요");
      else setCommentError(guestManageMode === "delete" ? "댓글을 삭제하지 못했습니다." : "댓글을 수정하지 못했습니다.");
    }
  }

  async function deletePublication() {
    if (!publication || !window.confirm("이 게시글을 삭제할까요? 삭제 후에는 공개되지 않습니다.")) {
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

  async function updateGuestPublication(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!publication || guestManagePassword.length < 8 || !guestTitle.trim() || !guestBody.trim()) return;
    try {
      const updated = await guestApi.updatePublication(publication.id, {
        password: guestManagePassword, title: guestTitle.trim(), body: guestBody.trim(), version: publication.version,
      });
      setPublication((current) => current ? { ...current, title: updated.title, body: updated.body, version: updated.version } : current);
      setGuestEditing(false);
      setMutationError("비회원 게시글을 수정했습니다.");
    } catch (requestError) {
      setMutationError(guestMutationError(requestError, "비회원 게시글을 수정하지 못했습니다."));
    }
  }

  async function deleteGuestPublication() {
    if (!publication || guestManagePassword.length < 8 || !window.confirm("비회원 게시글을 삭제할까요?")) return;
    try {
      await guestApi.deletePublication(publication.id, { password: guestManagePassword, version: publication.version });
      navigate("/", { replace: true });
    } catch (requestError) {
      setMutationError(guestMutationError(requestError, "비회원 게시글을 삭제하지 못했습니다."));
    }
  }

  async function reportPublication() {
    if (!publication) return;
    try {
      await trustApi.report({ targetType: "PUBLICATION", targetId: publication.id, reason: reportReason, detail: reportDetail.trim() || undefined });
      setMutationError("신고 접수 · 운영 검토 예정");
      setReportOpen(false);
      setReportDetail("");
    } catch (requestError) {
      setMutationError(requestError instanceof ApiError && requestError.status === 409 ? "이미 신고한 게시글입니다." : "신고를 접수하지 못했습니다.");
    }
  }

  async function reportComment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!reportingComment) return;
    try {
      await trustApi.report({ targetType: "COMMENT", targetId: reportingComment.id, reason: reportReason, detail: reportDetail.trim() || undefined });
      setCommentError("댓글 신고를 접수했습니다.");
      setReportingComment(null);
      setReportDetail("");
    } catch (requestError) {
      setCommentError(requestError instanceof ApiError && requestError.status === 409 ? "이미 신고한 댓글입니다." : "댓글 신고를 접수하지 못했습니다.");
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
        <div className="post-actions post-actions-start"><Link className="button button-soft" to="/">전체 글 보기</Link></div>
      </main>
    );
  }

  if (!publication) {
    return (
      <main className="page"><p className="list-state" role="status">게시글을 불러오는 중...</p></main>
    );
  }

  const board = publicationBoard(publication);
  return (
    <main className="page board-layout">
      <div className="board-main">
      <article className="post">
        <header className="post-header">
          <Link className="post-board" to={board.path}>{board.label}</Link>
          <h1>{publication.title}</h1>
          <p className="post-meta">
            {publication.authorId
              ? <Link to={`/members/${publication.authorId}`}><strong>{publication.authorNickname ?? "회원"}</strong></Link>
              : <strong>비회원</strong>}
            <time dateTime={publication.createdAt}>{formatDateTimeLong(publication.createdAt)}</time>
            {viewCount !== null ? <span>조회 {viewCount.toLocaleString("ko-KR")}</span> : null}
            <span>댓글 {comments.length}{commentsNextCursor ? "+" : ""}</span>
          </p>
        </header>
        {guestEditing ? (
          <form className="board-form guest-edit" onSubmit={updateGuestPublication}>
            <label>관리 비밀번호<input type="password" minLength={8} value={guestManagePassword} onChange={(event) => setGuestManagePassword(event.target.value)} /></label>
            <label>제목<input value={guestTitle} onChange={(event) => setGuestTitle(event.target.value)} /></label>
            <label>본문<textarea rows={10} value={guestBody} onChange={(event) => setGuestBody(event.target.value)} /></label>
            <button className="button button-primary" type="submit" disabled={guestManagePassword.length < 8}>수정 저장</button>
          </form>
        ) : <div className="post-body">{publication.body}</div>}
        <PublicationAttachments publicationId={publication.id} />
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
          {memberViewer && viewerId !== publication.authorId ? <button type="button" aria-expanded={reportOpen} onClick={() => setReportOpen((current) => !current)}>신고</button> : null}
          {memberViewer && viewerId === publication.authorId ? (
            <>
              <Link to={`/posts/${publication.id}/edit`}>수정</Link>
              <button className="danger" type="button" disabled={deleting} onClick={deletePublication}>{deleting ? "삭제 중..." : "삭제"}</button>
            </>
          ) : null}
          {guestView && !moderatorViewer ? (
            <>
              <button type="button" onClick={() => setGuestEditing((current) => !current)}>{guestEditing ? "수정 취소" : "비회원 수정"}</button>
              <button className="danger" type="button" onClick={() => void deleteGuestPublication()}>비회원 삭제</button>
            </>
          ) : null}
        </div>
        {mutationError ? <p className="action-notice" role="alert">{mutationError}</p> : null}
        {reportOpen ? (
          <form className="form-box board-form" onSubmit={(event) => { event.preventDefault(); void reportPublication(); }}>
            <h2>게시글 신고</h2>
            <label>사유<select value={reportReason} onChange={(event) => setReportReason(event.target.value as TrustReportReason)}><option value="SPAM">스팸·홍보</option><option value="ABUSE">욕설·괴롭힘</option><option value="PRIVACY">개인정보 노출</option><option value="ILLEGAL">불법·위험 정보</option><option value="OTHER">기타</option></select></label>
            <label>상세 설명<textarea maxLength={1000} value={reportDetail} onChange={(event) => setReportDetail(event.target.value)} /></label>
            <div className="post-actions post-actions-start"><button className="button button-primary" type="submit">신고 접수</button><button className="button button-soft" type="button" onClick={() => setReportOpen(false)}>취소</button></div>
          </form>
        ) : null}
      </article>
      <section className="publication-comments" id="comments" aria-labelledby="comments-heading" aria-busy={commentsLoading}>
        <SectionHeading id="comments-heading" title={<>댓글 <span className="comment-count">{comments.length}{commentsNextCursor ? "+" : ""}</span></>} />
        {commentError ? <p className="form-error" role="alert">{commentError}</p> : null}
        {reportingComment ? <form className="form-box board-form" onSubmit={reportComment}>
          <h3>댓글 신고</h3>
          <p>{reportingComment.body}</p>
          <label>사유<select value={reportReason} onChange={(event) => setReportReason(event.target.value as TrustReportReason)}><option value="SPAM">스팸·홍보</option><option value="ABUSE">욕설·괴롭힘</option><option value="PRIVACY">개인정보 노출</option><option value="ILLEGAL">불법·위험 정보</option><option value="OTHER">기타</option></select></label>
          <label>상세 설명<textarea maxLength={1000} value={reportDetail} onChange={(event) => setReportDetail(event.target.value)} /></label>
          <div className="post-actions post-actions-start"><button className="button button-primary" type="submit">신고 접수</button><button className="button button-soft" type="button" onClick={() => setReportingComment(null)}>취소</button></div>
        </form> : null}
        {commentsLoading ? (
          <p className="publication-comments-state" role="status">댓글을 불러오는 중...</p>
        ) : comments.length > 0 ? (
          <div className="publication-comment-list">
            <PublicationCommentThread
              comments={comments}
              replyingTo={replyingTo}
              memberViewer={memberViewer}
              guestViewer={guestViewer}
              viewerId={viewerId}
              guestPassword={guestPassword}
              commentBody={commentBody}
              commentSubmitting={commentSubmitting}
              onDelete={deleteComment}
              onEdit={editGuestComment}
              guestManageComment={guestManageComment}
              guestManageMode={guestManageMode}
              guestManagePassword={guestCommentManagePassword}
              guestEditBody={guestEditBody}
              onChangeGuestManagePassword={setGuestCommentManagePassword}
              onChangeGuestEditBody={setGuestEditBody}
              onCancelGuestManage={cancelGuestCommentManage}
              onSubmitGuestManage={submitGuestCommentManage}
              onReport={setReportingComment}
              onChangeGuestPassword={setGuestPassword}
              onReply={setReplyingTo}
              onCancelReply={() => setReplyingTo(null)}
              onChangeBody={setCommentBody}
              onSubmit={createComment}
            />
            {commentsNextCursor ? (
              <button className="button button-soft" type="button" disabled={commentsLoadingMore} onClick={() => void loadMoreComments()}>
                {commentsLoadingMore ? "불러오는 중..." : "댓글 더 보기"}
              </button>
            ) : null}
          </div>
        ) : null}
        {!replyingTo && (memberViewer || guestViewer) ? (
          <form className="publication-comment-form form-box" aria-label="댓글 작성" onSubmit={createComment} noValidate>
            {guestViewer ? <>
              <label>댓글 관리 비밀번호 입력<input type="password" minLength={8} value={guestPassword} onChange={(event) => setGuestPassword(event.target.value)} autoComplete="current-password" /></label>
            </> : null}
            <label>
              댓글
              <textarea
                aria-label="댓글"
                maxLength={5000}
                value={commentBody}
                onChange={(event) => setCommentBody(event.target.value)}
              />
            </label>
            <div className="publication-comment-submit">
              <span className="field-help">{commentBody.length.toLocaleString()}/5,000</span>
              <button className="button button-primary" type="submit" disabled={commentSubmitting || !commentBody.trim() || (guestViewer && guestPassword.length < 8)}>
                {commentSubmitting ? "등록 중..." : "댓글 등록"}
              </button>
            </div>
          </form>
        ) : !replyingTo && !moderatorViewer ? (
          <Link className="publication-login-prompt" to={`/login?next=/posts/${publication.id}#comments`}>로그인</Link>
        ) : null}
      </section>
      <SameBoardPosts publication={publication} />
      </div>
      <BoardSidebar />
    </main>
  );
}
