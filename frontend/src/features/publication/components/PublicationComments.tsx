import { type FormEvent, useEffect, useRef, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { adminModerationApi, ApiError, guestApi, postingRulesApi, publicationApi, type Comment, type CommentTarget } from "../../../api/client";
import { useAuth } from "../../../auth/AuthContext";
import { SectionHeading } from "../../../components/PostRows";
import type { PublicationCommentList } from "../usePublicationComments";
import { PublicationCommentThread } from "./PublicationCommentThread";
import { ReportForm } from "../../../components/ReportForm";
import { postingError, WRITING_OFF } from "../../../utils/postingError";
import { useDraft } from "../../../hooks/useDraft";

export function PublicationComments({ target, list }: { target: CommentTarget; list: PublicationCommentList }) {
  const navigate = useNavigate();
  const { member, status } = useAuth();
  const { hash } = useLocation();
  const loginPath = `/login?next=${target.path}#comments`;
  const section = useRef<HTMLElement>(null);
  // The comments exist only after the post is loaded, so the browser cannot follow the address by itself.
  useEffect(() => { if (hash === "#comments") section.current?.scrollIntoView?.(); }, [hash, target.id]);
  const { comments, setComments, nextCursor, loading, loadingMore, loadMore, error: commentError, setError: setCommentError } = list;
  const viewerId = member?.id ?? null;
  const memberViewer = member?.role === "MEMBER";
  const moderatorViewer = member?.role === "MODERATOR";
  const guestViewer = status === "anonymous";
  const [writing, setWriting] = useState(true);
  useEffect(() => {
    if (!guestViewer && !memberViewer) return;
    const controller = new AbortController();
    // The server refuses the comment anyway, so a failed lookup only leaves the form open.
    postingRulesApi.get(controller.signal).then((rules) => setWriting((memberViewer ? rules.memberWriting : rules.comments) !== false), () => undefined);
    return () => controller.abort();
  }, [guestViewer, memberViewer]);
  const canComment = (memberViewer || guestViewer) && writing;
  const [{ body: commentBody }, setComment] = useDraft(`comment:${target.kind ?? "PUBLICATION"}:${target.id}`, { body: "" });
  const setCommentBody = (body: string) => setComment({ body });
  const [commentSubmitting, setCommentSubmitting] = useState(false);
  const [replyingTo, setReplyingTo] = useState<Comment | null>(null);
  const [reportingComment, setReportingComment] = useState<Comment | null>(null);
  const [guestPassword, setGuestPassword] = useState("");
  const [managedComment, setManagedComment] = useState<Comment | null>(null);
  const [manageMode, setManageMode] = useState<"edit" | "delete" | null>(null);
  const [managePassword, setManagePassword] = useState("");
  const [editBody, setEditBody] = useState("");

  async function createComment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!commentBody.trim() || commentSubmitting) return;
    setCommentSubmitting(true);
    setCommentError(null);
    try {
      let created: Comment;
      if (guestViewer) {
        created = await guestApi.createComment(target, {
          password: guestPassword,
          body: commentBody.trim(),
          ...(replyingTo ? { parentCommentId: replyingTo.id } : {}),
        });
      } else {
        created = await publicationApi.createComment(target, {
          body: commentBody.trim(),
          ...(replyingTo ? { parentCommentId: replyingTo.id } : {}),
        });
      }
      setComments((current) => [...current, created]);
      setCommentBody("");
      setReplyingTo(null);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401 && !guestViewer) {
        navigate(loginPath, { replace: true });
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
      setManagedComment(comment);
      setManageMode("delete");
      setManagePassword("");
      setCommentError(null);
      return;
    }
    if (!window.confirm(moderatorViewer ? "운영자 권한으로 이 댓글을 삭제할까요?" : "이 댓글을 삭제할까요?")) return;
    setCommentError(null);
    try {
      if (moderatorViewer) await adminModerationApi.moderateComment(comment.id, "DELETE", "운영자 판단");
      else await publicationApi.deleteComment(target, comment.id, comment.version);
      setComments((current) => current.filter((item) => item.id !== comment.id));
    } catch (requestError) {
      const failed = requestError instanceof ApiError ? requestError.status : null;
      if (moderatorViewer && failed === 401) {
        navigate(loginPath, { replace: true });
      } else if (moderatorViewer && failed === 403) {
        // A moderator who has not entered the code of the second sign-in step.
        navigate(`/admin/mfa?next=${target.path}`);
      } else if (failed === 409) {
        setCommentError("댓글 변경됨 · 새로고침 필요");
      } else {
        setCommentError("댓글을 삭제하지 못했습니다.");
      }
    }
  }

  function startEdit(comment: Comment) {
    setManagedComment(comment);
    setManageMode("edit");
    setManagePassword("");
    setEditBody(comment.body);
    setCommentError(null);
  }

  function cancelManage() {
    setManagedComment(null);
    setManageMode(null);
    setManagePassword("");
  }

  async function submitManage(event: FormEvent<HTMLFormElement>, comment: Comment) {
    event.preventDefault();
    if (!manageMode || (guestViewer && managePassword.length < 8) || (manageMode === "edit" && !editBody.trim())) return;
    try {
      if (manageMode === "delete") {
        await guestApi.deleteComment(target, comment.id, { password: managePassword, version: comment.version });
        setComments((current) => current.filter((item) => item.id !== comment.id));
      } else {
        const input = { version: comment.version, body: editBody.trim() };
        const updated = guestViewer
          ? await guestApi.editComment(target, comment.id, { password: managePassword, ...input })
          : await publicationApi.editComment(target, comment.id, input);
        setComments((current) => current.map((item) => item.id === comment.id ? updated : item));
      }
      cancelManage();
      setCommentError(null);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401 && !guestViewer) navigate(loginPath, { replace: true });
      else if (requestError instanceof ApiError && requestError.status === 401) setCommentError("댓글 비밀번호가 일치하지 않습니다.");
      else if (requestError instanceof ApiError && requestError.status === 429) setCommentError("비밀번호 확인 횟수 초과 · 잠시 후 재시도");
      else if (requestError instanceof ApiError && requestError.status === 409) setCommentError("댓글 변경됨 · 새로고침 필요");
      else setCommentError(manageMode === "delete" ? "댓글을 삭제하지 못했습니다." : postingError(requestError, "댓글을 수정하지 못했습니다."));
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
            moderatorViewer={moderatorViewer}
            guestViewer={guestViewer}
            canReply={canComment}
            viewerId={viewerId}
            guestPassword={guestPassword}
            commentBody={commentBody}
            commentSubmitting={commentSubmitting}
            onDelete={deleteComment}
            onEdit={startEdit}
            managedComment={managedComment}
            manageMode={manageMode}
            managePassword={managePassword}
            editBody={editBody}
            onChangeManagePassword={setManagePassword}
            onChangeEditBody={setEditBody}
            onCancelManage={cancelManage}
            onSubmitManage={submitManage}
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
      ) : memberViewer ? (
        <p className="section-note">{WRITING_OFF}</p>
      ) : !replyingTo && !moderatorViewer ? (
        <Link className="publication-login-prompt" to={loginPath}>로그인</Link>
      ) : null}
    </section>
  );
}
