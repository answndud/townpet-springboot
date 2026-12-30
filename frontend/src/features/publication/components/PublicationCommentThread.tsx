import { type FormEvent, type ReactNode, useEffect, useMemo, useRef } from "react";
import { type Comment } from "../../../api/client";
import { formatDateTime } from "../../../utils/date";

type PublicationCommentThreadProps = {
  comments: Comment[];
  replyingTo: Comment | null;
  memberViewer: boolean;
  moderatorViewer: boolean;
  guestViewer: boolean;
  canReply: boolean;
  viewerId: string | null;
  guestPassword: string;
  commentBody: string;
  commentSubmitting: boolean;
  onDelete: (comment: Comment) => void;
  onEdit: (comment: Comment) => void;
  managedComment: Comment | null;
  manageMode: "edit" | "delete" | null;
  editBody: string;
  managePassword: string;
  onChangeEditBody: (value: string) => void;
  onChangeManagePassword: (value: string) => void;
  onCancelManage: () => void;
  onSubmitManage: (event: FormEvent<HTMLFormElement>, comment: Comment) => void;
  onReport: (comment: Comment) => void;
  onChangeGuestPassword: (value: string) => void;
  onReply: (comment: Comment) => void;
  onCancelReply: () => void;
  onChangeBody: (value: string) => void;
  onSubmit: (event: FormEvent<HTMLFormElement>) => void;
};

type CommentItemProps = Omit<PublicationCommentThreadProps, "comments" | "replyingTo"> & {
  comment: Comment;
  children: ReactNode;
  isReplying: boolean;
};

function CommentItem({
  comment,
  children,
  isReplying,
  memberViewer,
  moderatorViewer,
  guestViewer,
  canReply,
  viewerId,
  guestPassword,
  commentBody,
  commentSubmitting,
  onDelete,
  onEdit,
  managedComment,
  manageMode,
  editBody,
  managePassword,
  onChangeEditBody,
  onChangeManagePassword,
  onCancelManage,
  onSubmitManage,
  onReport,
  onChangeGuestPassword,
  onReply,
  onCancelReply,
  onChangeBody,
  onSubmit,
}: CommentItemProps) {
  const replyButtonRef = useRef<HTMLButtonElement>(null);
  const wasReplying = useRef(false);

  useEffect(() => {
    if (wasReplying.current && !isReplying) replyButtonRef.current?.focus();
    wasReplying.current = isReplying;
  }, [isReplying]);

  return (
    <article className={comment.parentCommentId ? "publication-comment publication-comment-reply" : "publication-comment"} data-comment-id={comment.id}>
      <div className="publication-comment-meta">
        <strong>{comment.authorType === "GUEST" ? "비회원" : comment.authorNickname ?? "회원"}</strong>
        <time dateTime={comment.createdAt}>{formatDateTime(comment.createdAt)}{comment.updatedAt !== comment.createdAt ? " · 수정됨" : null}</time>
        {(memberViewer && viewerId === comment.authorId) || (guestViewer && comment.authorType === "GUEST") ? <>
          <button className="comment-action" type="button" onClick={() => onEdit(comment)}>수정</button>
          <button className="comment-action comment-action-danger" type="button" onClick={() => onDelete(comment)}>삭제</button>
        </> : null}
        {moderatorViewer ? <button className="comment-action comment-action-danger" type="button" onClick={() => onDelete(comment)}>운영자 삭제</button> : null}
        {guestViewer || (memberViewer && viewerId !== comment.authorId) ? <button className="comment-action" type="button" onClick={() => onReport(comment)}>신고</button> : null}
        {canReply ? <button ref={replyButtonRef} className="comment-action" type="button" onClick={() => onReply(comment)} aria-expanded={isReplying} aria-controls={`reply-form-${comment.id}`}>답글</button> : null}
      </div>
      {comment.parentCommentId ? <span className="publication-comment-reply-label">답글</span> : null}
      <p>{comment.body}</p>
      {managedComment?.id === comment.id ? (
        <form className="publication-comment-form publication-comment-form-inline" aria-label={manageMode === "delete" ? "비회원 댓글 삭제 확인" : guestViewer ? "비회원 댓글 수정" : "댓글 수정"} onSubmit={(event) => onSubmitManage(event, comment)}>
          {guestViewer ? <label>댓글 비밀번호<input name="password" type="password" minLength={8} maxLength={72} autoComplete="current-password" value={managePassword} onChange={(event) => onChangeManagePassword(event.target.value)} required /></label> : null}
          {manageMode === "edit" ? <label>댓글 내용<textarea maxLength={5000} value={editBody} onChange={(event) => onChangeEditBody(event.target.value)} required /></label> : null}
          <div className="publication-comment-submit">
            <button className="button button-primary" type="submit">{manageMode === "edit" ? "수정 저장" : "댓글 삭제"}</button>
            <button className="button button-soft" type="button" onClick={onCancelManage}>취소</button>
          </div>
        </form>
      ) : null}
      {isReplying ? (
        <form id={`reply-form-${comment.id}`} className="publication-comment-form publication-comment-form-inline" aria-label="답글 작성" onSubmit={onSubmit} noValidate>
          <div className="publication-replying">
            <span>답글 작성</span>
            <button className="comment-action" type="button" onClick={onCancelReply}>취소</button>
          </div>
          <label>
            답글
            <textarea aria-label="답글" maxLength={5000} value={commentBody} onChange={(event) => onChangeBody(event.target.value)} autoFocus />
          </label>
          {guestViewer ? <>
            <label>댓글 관리 비밀번호 입력<input type="password" minLength={8} value={guestPassword} onChange={(event) => onChangeGuestPassword(event.target.value)} autoComplete="current-password" /></label>
          </> : null}
          <div className="publication-comment-submit">
            <span className="field-help">{commentBody.length.toLocaleString()}/5,000</span>
            <button className="button button-primary" type="submit" disabled={commentSubmitting || !commentBody.trim() || (guestViewer && guestPassword.length < 8)}>{commentSubmitting ? "등록 중..." : "답글 등록"}</button>
          </div>
        </form>
      ) : null}
      {children}
    </article>
  );
}

export function PublicationCommentThread({ comments, replyingTo, ...props }: PublicationCommentThreadProps) {
  const { commentsByParent, roots } = useMemo(() => {
    const known = new Set(comments.map((comment) => comment.id));
    const roots: Array<Comment | string> = [];
    const grouped = new Map<string | null, Comment[]>();
    for (const comment of comments) {
      const siblings = grouped.get(comment.parentCommentId) ?? [];
      siblings.push(comment);
      grouped.set(comment.parentCommentId, siblings);
      if (!comment.parentCommentId) roots.push(comment);
      // The list runs oldest first, so a parent that has not come yet was removed: only its id is left.
      else if (!known.has(comment.parentCommentId) && siblings.length === 1) roots.push(comment.parentCommentId);
    }
    return { commentsByParent: grouped, roots };
  }, [comments]);

  function renderReplies(parentId: string): ReactNode {
    const replies = commentsByParent.get(parentId);
    return replies ? <div className="publication-comment-children">{replies.map(renderComment)}</div> : null;
  }
  function renderComment(comment: Comment): ReactNode {
    return <CommentItem {...props} comment={comment} key={comment.id} isReplying={replyingTo?.id === comment.id}>{renderReplies(comment.id)}</CommentItem>;
  }

  return <>{roots.map((root) => typeof root === "string"
    ? <article className="publication-comment" key={root}><p className="field-help">볼 수 없는 댓글입니다</p>{renderReplies(root)}</article>
    : renderComment(root))}</>;
}
