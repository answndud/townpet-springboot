import { type FormEvent, useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import {
  ApiError,
  guestApi,
  publicationApi,
  trustApi,
  type Comment,
  type Bookmark,
  type Relationship,
  type Publication,
  type Reaction,
  type TrustReportReason,
} from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import { formatDateTimeLong } from "../../utils/date";
import { setDynamicSeo } from "../../utils/seo";
import { PublicationCommentThread } from "./components/PublicationCommentThread";

const PUBLICATION_BOARD_META: Record<Publication["type"], { label: string; path: string }> = {
  FREE_BOARD: { label: "자유게시판", path: "" },
  QA_QUESTION: { label: "질문·답변", path: "questions" },
  PET_SHOWCASE: { label: "반려동물 자랑", path: "showcase" },
  PRODUCT_REVIEW: { label: "용품 후기", path: "product-reviews" },
};

function publicationBoardLink(publication: Publication) {
  const board = PUBLICATION_BOARD_META[publication.type];
  if (!publication.animalInterestCode) return "/?view=all";
  const animalCode = publication.animalInterestCode.toLowerCase();
  return board.path ? `/animals/${animalCode}/${board.path}` : `/animals/${animalCode}`;
}

function ActionIcon({ type }: { type: "like" | "bookmark" }) {
  return (
    <svg className="publication-action-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      {type === "like" ? (
        <path d="M20.8 8.7c0 5.5-8.8 10.2-8.8 10.2S3.2 14.2 3.2 8.7C3.2 6.2 5 4.5 7.3 4.5c1.8 0 3.2 1 4.1 2.4.9-1.4 2.3-2.4 4.1-2.4 2.3 0 5.3 1.7 5.3 4.2Z" />
      ) : (
        <path d="M6 3.5h12v17l-6-3.7-6 3.7v-17Z" />
      )}
    </svg>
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
    setBookmark({ active: false });
    setBookmarkLoading(true);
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
    if (!publication) return;
    const memberCanBookmark = authMember?.role === "MEMBER";
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      publicationApi
        .reaction(publication.id, controller.signal)
        .then(setReaction)
        .catch((requestError: unknown) => {
          if (requestError instanceof DOMException && requestError.name === "AbortError") return;
        })
        .finally(() => setReactionLoading(false));
      if (memberCanBookmark) {
        publicationApi
          .bookmark(publication.id, controller.signal)
          .then(setBookmark)
          .catch((requestError: unknown) => {
            if (requestError instanceof DOMException && requestError.name === "AbortError") return;
          })
          .finally(() => setBookmarkLoading(false));
      } else {
        setBookmarkLoading(false);
      }
    }, 120);
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [authMember?.id, authMember?.role, publication?.id]);

  useEffect(() => {
    if (!publication) return;
    const timer = window.setTimeout(() => {
      void publicationApi.view(publication.id).then((result) => setViewCount(result.viewCount)).catch(() => undefined);
    }, 240);
    return () => window.clearTimeout(timer);
  }, [publication?.id]);

  useEffect(() => {
    if (!publication?.authorId || !viewerId || viewerId === publication.authorId) return;
    const controller = new AbortController();
    publicationApi
      .relationship(publication.authorId, controller.signal)
      .then(setRelationship)
      .catch((requestError: unknown) => {
        if (requestError instanceof DOMException && requestError.name === "AbortError") return;
      });
    return () => controller.abort();
  }, [publication?.authorId, viewerId]);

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
      navigate("/?view=all", { replace: true });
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
      <main className="page publication-page publication-state-page">
        <section className="surface-card">
          <p className="eyebrow">게시글 상세</p>
          <h1>글을 열 수 없습니다</h1>
          <p role="alert">{error}</p>
          <Link className="button button-soft" to="/?view=all">게시판으로</Link>
        </section>
      </main>
    );
  }

  if (!publication) {
    return (
      <main className="page publication-page">
        <section className="surface-card" role="status">게시글을 불러오는 중...</section>
      </main>
    );
  }

  return (
    <main className="page publication-page publication-detail-page">
      <div className="publication-detail-nav">
        <Link className="publication-text-link" to="/">홈으로</Link>
        <div className="publication-detail-actions">
          {memberViewer && viewerId === publication.authorId ? (
            <>
              <Link className="button button-soft" to={`/posts/${publication.id}/edit`}>수정</Link>
              <button
                className="button button-danger"
                type="button"
                disabled={deleting}
                onClick={deletePublication}
              >
                {deleting ? "삭제 중..." : "삭제"}
              </button>
            </>
          ) : null}
          {guestView && !moderatorViewer ? <>
            <button className="button button-soft" type="button" onClick={() => setGuestEditing((current) => !current)}>{guestEditing ? "수정 취소" : "비회원 수정"}</button>
            <button className="button button-danger" type="button" onClick={() => void deleteGuestPublication()}>비회원 삭제</button>
          </> : null}
          {!moderatorViewer ? <Link className="button button-write" to="/posts/new"><span className="button-write-icon" aria-hidden="true">＋</span><span>글쓰기</span></Link> : null}
          <button className="button button-soft" type="button" disabled={shareSubmitting} onClick={sharePublication}>
            {shareSubmitting ? "공유 중..." : "공유"}
          </button>
          {memberViewer && viewerId !== publication.authorId ? <button className="button button-soft" type="button" onClick={() => setReportOpen((current) => !current)}>신고</button> : null}
        </div>
      </div>
      {reportOpen ? (
        <form className="surface-card publication-fields" onSubmit={(event) => { event.preventDefault(); void reportPublication(); }}>
          <h2>게시글 신고</h2>
          <label>사유<select value={reportReason} onChange={(event) => setReportReason(event.target.value as TrustReportReason)}><option value="SPAM">스팸·홍보</option><option value="ABUSE">욕설·괴롭힘</option><option value="PRIVACY">개인정보 노출</option><option value="ILLEGAL">불법·위험 정보</option><option value="OTHER">기타</option></select></label>
          <label>상세 설명<textarea maxLength={1000} value={reportDetail} onChange={(event) => setReportDetail(event.target.value)} /></label>
          <div className="profile-actions"><button className="button button-primary" type="submit">신고 접수</button><button className="button button-soft" type="button" onClick={() => setReportOpen(false)}>취소</button></div>
        </form>
      ) : null}
      {mutationError ? (
        <p className="form-error publication-error" role="alert">{mutationError}</p>
      ) : null}
      <article className="surface-card publication-detail-card">
        <div className="publication-detail-chips">
          <Link className="publication-chip publication-chip-primary publication-chip-link" to={publicationBoardLink(publication)}>
            {PUBLICATION_BOARD_META[publication.type].label}
          </Link>
        </div>
        <header className="publication-detail-heading">
          <h1>{publication.title}</h1>
          <div className="publication-author-row">
            <span className="publication-avatar" aria-hidden="true">T</span>
            <div>
              {publication.authorId ? (
                <Link to={`/members/${publication.authorId}`}><strong>TownPet 회원</strong></Link>
              ) : (
                <strong>비회원</strong>
              )}
              <p>{formatDateTimeLong(publication.createdAt)}</p>
            </div>
          </div>
          {viewCount !== null ? <span className="publication-view-count">조회 {viewCount.toLocaleString("ko-KR")}</span> : null}
        </header>
        {guestEditing ? (
          <form className="publication-guest-edit" onSubmit={updateGuestPublication}>
            <label>관리 비밀번호<input type="password" minLength={8} value={guestManagePassword} onChange={(event) => setGuestManagePassword(event.target.value)} /></label>
            <label>제목<input value={guestTitle} onChange={(event) => setGuestTitle(event.target.value)} /></label>
            <label>본문<textarea value={guestBody} onChange={(event) => setGuestBody(event.target.value)} /></label>
            <button className="button button-primary" type="submit" disabled={guestManagePassword.length < 8}>수정 저장</button>
          </form>
        ) : <div className="publication-body">{publication.body}</div>}
        <div className="publication-engagement-row">
          <div className="publication-engagement-group" aria-label="게시글 반응">
            {memberViewer ? (
              <button
                className={reaction.active ? "engagement-button engagement-button-like active" : "engagement-button engagement-button-like"}
                type="button"
                aria-label={reaction.active ? "좋아요 취소" : "좋아요"}
                aria-pressed={reaction.active}
                disabled={reactionLoading || reactionSubmitting}
                onClick={setPublicationReaction}
              >
                <ActionIcon type="like" /> 좋아요 {reaction.count}
              </button>
            ) : moderatorViewer ? (
              <span className="engagement-stat" aria-label="좋아요 수"><ActionIcon type="like" /> 좋아요 {reaction.count}</span>
            ) : (
              <Link className="engagement-button engagement-button-like" to={`/login?next=/posts/${publication.id}`}>
                <ActionIcon type="like" /> 좋아요 {reaction.count}
              </Link>
            )}
            {memberViewer ? (
              <button
                className={bookmark.active ? "engagement-button engagement-button-bookmark active" : "engagement-button engagement-button-bookmark"}
                type="button"
                aria-label={bookmark.active ? "저장 취소" : "저장"}
                aria-pressed={bookmark.active}
                disabled={bookmarkLoading || bookmarkSubmitting}
                onClick={setPublicationBookmark}
              >
                <ActionIcon type="bookmark" /> 저장
              </button>
            ) : moderatorViewer ? (
              <span className="engagement-note">저장은 회원 전용</span>
            ) : (
              <Link className="engagement-button engagement-button-bookmark" to={`/login?next=/posts/${publication.id}`}>
                <ActionIcon type="bookmark" /> 저장
              </Link>
            )}
          </div>
          {memberViewer && publication.authorId && viewerId !== publication.authorId ? (
            <div className="publication-engagement-group publication-relationship-actions" aria-label="작성자 관계">
              <button
                className={relationship.following ? "engagement-button active" : "engagement-button"}
                type="button"
                aria-label={relationship.following ? "팔로우 취소" : "팔로우"}
                aria-pressed={relationship.following}
                disabled={relationshipSubmitting}
                onClick={() => setPublicationRelationship("following")}
              >
                {relationship.following ? "팔로잉" : "팔로우"}
              </button>
              <button
                className={relationship.blocking ? "engagement-button engagement-button-danger active" : "engagement-button engagement-button-danger"}
                type="button"
                aria-label={relationship.blocking ? "차단 해제" : "차단"}
                aria-pressed={relationship.blocking}
                disabled={relationshipSubmitting}
                onClick={() => setPublicationRelationship("blocking")}
              >
                {relationship.blocking ? "차단 해제" : "차단"}
              </button>
            </div>
          ) : null}
        </div>
      </article>
      <section className="surface-card publication-comments" id="comments" aria-labelledby="comments-heading" aria-busy={commentsLoading}>
        <div className="publication-comments-heading">
          <h2 id="comments-heading">댓글 <span className="publication-comment-count">{comments.length}</span></h2>
        </div>
        {commentError ? <p className="form-error publication-error" role="alert">{commentError}</p> : null}
        {reportingComment ? <form className="surface-card publication-fields" onSubmit={reportComment}>
          <h3>댓글 신고</h3>
          <p>{reportingComment.body}</p>
          <label>사유<select value={reportReason} onChange={(event) => setReportReason(event.target.value as TrustReportReason)}><option value="SPAM">스팸·홍보</option><option value="ABUSE">욕설·괴롭힘</option><option value="PRIVACY">개인정보 노출</option><option value="ILLEGAL">불법·위험 정보</option><option value="OTHER">기타</option></select></label>
          <label>상세 설명<textarea maxLength={1000} value={reportDetail} onChange={(event) => setReportDetail(event.target.value)} /></label>
          <div className="profile-actions"><button className="button button-primary" type="submit">신고 접수</button><button className="button button-soft" type="button" onClick={() => setReportingComment(null)}>취소</button></div>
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
          <form className="publication-comment-form" aria-label="댓글 작성" onSubmit={createComment} noValidate>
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
    </main>
  );
}
