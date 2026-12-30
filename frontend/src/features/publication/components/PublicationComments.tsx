import { type FormEvent, useEffect, useRef, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { ApiError, guestApi, postingRulesApi, publicationApi, type Comment } from "../../../api/client";
import { useAuth } from "../../../auth/AuthContext";
import { SectionHeading } from "../../../components/PostRows";
import type { PublicationCommentList } from "../usePublicationComments";
import { PublicationCommentThread } from "./PublicationCommentThread";
import { ReportForm } from "../../../components/ReportForm";
import { postingError } from "../../../utils/postingError";

export function PublicationComments({ publicationId, list }: { publicationId: string; list: PublicationCommentList }) {
  const navigate = useNavigate();
  const { member, status } = useAuth();
  const { hash } = useLocation();
  const section = useRef<HTMLElement>(null);
  // The comments exist only after the post is loaded, so the browser cannot follow the address by itself.
  useEffect(() => { if (hash === "#comments") section.current?.scrollIntoView?.(); }, [hash, publicationId]);
  const { comments, setComments, nextCursor, loading, loadingMore, loadMore, error: commentError, setError: setCommentError } = list;
  const viewerId = member?.id ?? null;
  const memberViewer = member?.role === "MEMBER";
  const moderatorViewer = member?.role === "MODERATOR";
  const guestViewer = status === "anonymous";
  const [guestWriting, setGuestWriting] = useState(true);
  useEffect(() => {
    if (!guestViewer) return;
    const controller = new AbortController();
    // The server refuses the comment anyway, so a failed lookup only leaves the form open.
    postingRulesApi.guests(controller.signal).then((guests) => setGuestWriting(guests.comments !== false), () => undefined);
    return () => controller.abort();
  }, [guestViewer]);
  const canComment = memberViewer || (guestViewer && guestWriting);
  const [commentBody, setCommentBody] = useState("");
  const [commentSubmitting, setCommentSubmitting] = useState(false);
  const [replyingTo, setReplyingTo] = useState<Comment | null>(null);
  const [reportingComment, setReportingComment] = useState<Comment | null>(null);
  const [guestPassword, setGuestPassword] = useState("");
  const [guestManageComment, setGuestManageComment] = useState<Comment | null>(null);
  const [guestManageMode, setGuestManageMode] = useState<"edit" | "delete" | null>(null);
  const [guestCommentManagePassword, setGuestCommentManagePassword] = useState("");
  const [guestEditBody, setGuestEditBody] = useState("");

  async function createComment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!commentBody.trim() || commentSubmitting) return;
    setCommentSubmitting(true);
    setCommentError(null);
    try {
      let created: Comment;
      if (guestViewer) {
        created = await guestApi.createComment(publicationId, {
          password: guestPassword,
          body: commentBody.trim(),
          ...(replyingTo ? { parentCommentId: replyingTo.id } : {}),
        });
      } else {
        created = await publicationApi.createComment(publicationId, {
          body: commentBody.trim(),
          ...(replyingTo ? { parentCommentId: replyingTo.id } : {}),
        });
      }
      setComments((current) => [...current, created]);
      setCommentBody("");
      setReplyingTo(null);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401 && !guestViewer) {
        navigate(`/login?next=/posts/${publicationId}#comments`, { replace: true });
      } else if (requestError instanceof ApiError && requestError.status === 401 && guestViewer) {
        setCommentError("비회원 댓글 등록 실패 · 입력값 오류");
      } else if (requestError instanceof ApiError && requestError.status === 400) {
        setCommentError(postingError(requestError, "답글은 1단계까지"));
      } else if (requestError instanceof ApiError && requestError.status === 404) {
        setCommentError("댓글 작성 불가 게시글");
      } else {
        setCommentError(postingError(requestError, "댓글을 등록하지 못했습니다."));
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
    if (!window.confirm("이 댓글을 삭제할까요?")) return;
    setCommentError(null);
    try {
      await publicationApi.deleteComment(publicationId, comment.id, comment.version);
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
    if (!guestManageMode || guestCommentManagePassword.length < 8) return;
    try {
      if (guestManageMode === "delete") {
        await guestApi.deleteComment(publicationId, comment.id, { password: guestCommentManagePassword, version: comment.version });
        setComments((current) => current.filter((item) => item.id !== comment.id));
      } else {
        const updated = await guestApi.editComment(publicationId, comment.id, { password: guestCommentManagePassword, version: comment.version, body: guestEditBody.trim() });
        setComments((current) => current.map((item) => item.id === comment.id ? updated : item));
      }
      cancelGuestCommentManage();
      setCommentError(null);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) setCommentError("댓글 비밀번호가 일치하지 않습니다.");
      else if (requestError instanceof ApiError && requestError.status === 429) setCommentError("비밀번호 확인 횟수 초과 · 잠시 후 재시도");
      else if (requestError instanceof ApiError && requestError.status === 409) setCommentError("댓글 변경됨 · 새로고침 필요");
      else setCommentError(guestManageMode === "delete" ? "댓글을 삭제하지 못했습니다." : postingError(requestError, "댓글을 수정하지 못했습니다."));
    }
  }

  return (
    <section ref={section} className="publication-comments" id="comments" aria-labelledby="comments-heading" aria-busy={loading}>
      <SectionHeading id="comments-heading" title={<>댓글 <span className="comment-count">{comments.length}{nextCursor ? "+" : ""}</span></>} />
      {commentError ? <p className="form-error" role="alert">{commentError}</p> : null}
      {reportingComment ? (
        <ReportForm
          key={reportingComment.id}
          heading={<><h3>댓글 신고</h3><p>{reportingComment.body}</p></>}
          targetType="COMMENT"
          targetId={reportingComment.id}
          targetName="댓글"
          onMessage={setCommentError}
          onClose={() => setReportingComment(null)}
        />
      ) : null}
      {loading ? (
        <p className="publication-comments-state" role="status">댓글을 불러오는 중...</p>
      ) : comments.length > 0 ? (
        <div className="publication-comment-list">
          <PublicationCommentThread
            comments={comments}
            replyingTo={replyingTo}
            memberViewer={memberViewer}
            guestViewer={guestViewer}
            canReply={canComment}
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
          {nextCursor ? (
            <button className="button button-soft" type="button" disabled={loadingMore} onClick={() => void loadMore()}>
              {loadingMore ? "불러오는 중..." : "댓글 더 보기"}
            </button>
          ) : null}
        </div>
      ) : null}
      {!replyingTo && canComment ? (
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
        <Link className="publication-login-prompt" to={`/login?next=/posts/${publicationId}#comments`}>로그인</Link>
      ) : null}
    </section>
  );
}
