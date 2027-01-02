import { type FormEvent, useEffect, useRef, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { adminModerationApi } from "../../../api/admin";
import { ApiError, guestApi, postingRulesApi, publicationApi, type Comment, type CommentTarget } from "../../../api/client";
import { askHideReason } from "../../../utils/hideReason";
import { useAuth } from "../../../auth/AuthContext";
import { SectionHeading } from "../../../components/PostRows";
import type { PublicationCommentList } from "../usePublicationComments";
import { CommentForm } from "./CommentForm";
import { PublicationCommentThread } from "./PublicationCommentThread";
import { ReportForm } from "../../../components/ReportForm";
import { postingError, WRITING_OFF } from "../../../utils/postingError";
import { useDraft } from "../../../hooks/useDraft";

const NEW = "new";

export function PublicationComments({ target, list }: { target: CommentTarget; list: PublicationCommentList }) {
  const navigate = useNavigate();
  const { member, status } = useAuth();
  const { hash } = useLocation();
  const loginPath = `/login?next=${encodeURIComponent(`${target.path}#comments`)}`;
  const section = useRef<HTMLElement>(null);
  // The comments exist only after the post is loaded, so the browser cannot follow the address by itself.
  useEffect(() => { if (hash === "#comments") section.current?.scrollIntoView?.(); }, [hash, target.id]);
  const { comments, setComments, nextCursor, loading, loadingMore, loadMore, error: listError } = list;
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
  // Under the comment it is about, or at the form for a new comment.
  const [notice, setNotice] = useState<{ at: string; text: string; accepted?: boolean } | null>(null);
  const [reportingComment, setReportingComment] = useState<Comment | null>(null);
  const [guestPassword, setGuestPassword] = useState("");
  const [managedComment, setManagedComment] = useState<Comment | null>(null);
  const [manageMode, setManageMode] = useState<"edit" | "delete" | null>(null);
  const [managePassword, setManagePassword] = useState("");
  const [editBody, setEditBody] = useState("");

  const fail = (at: string, text: string) => setNotice({ at, text });

  async function createComment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setCommentSubmitting(true);
    setNotice(null);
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
        fail(replyingTo?.id ?? NEW, "비회원 댓글 등록 실패 · 입력값 오류");
      } else if (requestError instanceof ApiError && requestError.status === 400) {
        fail(replyingTo?.id ?? NEW, postingError(requestError, "댓글을 등록하지 못했습니다."));
      } else if (requestError instanceof ApiError && requestError.status === 404) {
        fail(replyingTo?.id ?? NEW, "댓글 작성 불가 게시글");
      } else {
        fail(replyingTo?.id ?? NEW, postingError(requestError, "댓글을 등록하지 못했습니다."));
      }
    } finally {
      setCommentSubmitting(false);
    }
  }

  async function deleteComment(comment: Comment) {
    if (!moderatorViewer && comment.authorType === "GUEST") {
      setManagedComment(comment);
      setManageMode("delete");
      setManagePassword("");
      setNotice(null);
      return;
    }
    const reason = moderatorViewer ? askHideReason("댓글을") : null;
    if (moderatorViewer ? !reason : !window.confirm("이 댓글을 삭제할까요?")) return;
    setNotice(null);
    try {
      if (reason) await adminModerationApi.moderateComment(comment.id, "DELETE", reason);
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
        fail(comment.id, "댓글 변경됨 · 새로고침 필요");
      } else {
        fail(comment.id, moderatorViewer ? "댓글을 숨기지 못했습니다." : "댓글을 삭제하지 못했습니다.");
      }
    }
  }

  async function likeComment(comment: Comment) {
    if (!memberViewer) { navigate(loginPath); return; }
    setNotice(null);
    try {
      const like = await publicationApi.likeComment(target, comment.id, !comment.liked);
      setComments((current) => current.map((item) => item.id === comment.id ? { ...item, liked: like.active, likeCount: like.count } : item));
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) navigate(loginPath, { replace: true });
      else fail(comment.id, "댓글을 추천하지 못했습니다.");
    }
  }

  function startEdit(comment: Comment) {
    setManagedComment(comment);
    setManageMode("edit");
    setManagePassword("");
    setEditBody(comment.body);
    setNotice(null);
  }

  function cancelManage() {
    setManagedComment(null);
    setManageMode(null);
    setManagePassword("");
  }

  async function submitManage(event: FormEvent<HTMLFormElement>, comment: Comment) {
    event.preventDefault();
    if (!manageMode) return;
    try {
      if (manageMode === "delete") {
        await guestApi.deleteComment(target, comment.id, { password: managePassword, version: comment.version });
        setComments((current) => current.filter((item) => item.id !== comment.id));
      } else {
        const input = { version: comment.version, body: editBody.trim() };
        const updated = comment.authorType === "GUEST"
          ? await guestApi.editComment(target, comment.id, { password: managePassword, ...input })
          : await publicationApi.editComment(target, comment.id, input);
        setComments((current) => current.map((item) => item.id === comment.id ? { ...updated, liked: item.liked, likeCount: item.likeCount } : item));
      }
      cancelManage();
      setNotice(null);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401 && comment.authorType !== "GUEST") navigate(loginPath, { replace: true });
      else if (requestError instanceof ApiError && requestError.status === 401) fail(comment.id, "댓글 비밀번호가 일치하지 않습니다.");
      else if (requestError instanceof ApiError && requestError.status === 429) fail(comment.id, "비밀번호 확인 횟수 초과 · 잠시 후 재시도");
      else if (requestError instanceof ApiError && requestError.status === 409) fail(comment.id, "댓글 변경됨 · 새로고침 필요");
      else fail(comment.id, manageMode === "delete" ? "댓글을 삭제하지 못했습니다." : postingError(requestError, "댓글을 수정하지 못했습니다."));
    }
  }

  const noticeAt = (at: string) => notice?.at === at ? <p className={notice.accepted ? "action-notice" : "form-error"} role={notice.accepted ? "status" : "alert"}>{notice.text}</p> : null;
  const below = (comment: Comment) => (
    <>
      {noticeAt(comment.id)}
      {reportingComment?.id === comment.id ? (
        <ReportForm
          heading={<h3>댓글 신고</h3>}
          targetType="COMMENT"
          targetId={comment.id}
          targetName="댓글"
          onMessage={(text, accepted) => setNotice({ at: comment.id, text, accepted })}
          onClose={() => setReportingComment(null)}
        />
      ) : null}
    </>
  );

  return (
    <section ref={section} className="publication-comments" id="comments" aria-labelledby="comments-heading" aria-busy={loading}>
      <SectionHeading id="comments-heading" title={<>댓글 <span className="comment-count">{comments.length}{nextCursor ? "+" : ""}</span></>} />
      {listError ? <p className="form-error" role="alert">{listError}</p> : null}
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
            postAuthorId={target.authorId ?? null}
            onLike={likeComment}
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
            onReport={(comment) => { setNotice(null); setReportingComment((current) => current?.id === comment.id ? null : comment); }}
            below={below}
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
      {noticeAt(NEW)}
      {!replyingTo && canComment ? (
        <CommentForm
          className="form-box"
          label="댓글 작성"
          onSubmit={createComment}
          body={{ label: "댓글", placeholder: "댓글을 입력하세요", value: commentBody, onChange: setCommentBody }}
          password={guestViewer ? { label: "댓글 관리 비밀번호", value: guestPassword, onChange: setGuestPassword } : undefined}
          submitLabel={commentSubmitting ? "등록 중..." : "댓글 등록"}
        />
      ) : memberViewer && !writing ? (
        <p className="section-note">{WRITING_OFF}</p>
      ) : !replyingTo && !member ? (
        <Link className="publication-login-prompt" to={loginPath}>로그인하고 댓글 쓰기</Link>
      ) : null}
    </section>
  );
}
