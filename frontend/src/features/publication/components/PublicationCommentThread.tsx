import { type FormEvent, type ReactNode, useEffect, useMemo, useRef } from "react";
import { type Comment } from "../../../api/client";
import { formatCommentTime } from "../../../utils/date";
import { canStillEdit } from "../../../utils/editWindow";
import { CommentForm } from "./CommentForm";

type PublicationCommentThreadProps = {
  comments: Comment[];
  replyingTo: Comment | null;
  memberViewer: boolean;
  moderatorViewer: boolean;
  guestViewer: boolean;
  canReply: boolean;
  viewerId: string | null;
  postAuthorId: string | null;
  onLike: (comment: Comment) => void;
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
  onSubmitManage: (event: FormEvent<HTMLFormElement>, comment: Comment) => Promise<void>;
  onReport: (comment: Comment) => void;
  /** What belongs under one comment: its report form and the answer to the last action on it. */
  below: (comment: Comment) => ReactNode;
  onChangeGuestPassword: (value: string) => void;
  onReply: (comment: Comment) => void;
  onCancelReply: () => void;
  onChangeBody: (value: string) => void;
  onSubmit: (event: FormEvent<HTMLFormElement>) => Promise<void>;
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
  postAuthorId,
  onLike,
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
  below,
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
        {comment.authorId && comment.authorId === postAuthorId ? <span className="comment-by-poster">글쓴이</span> : null}
        <time dateTime={comment.createdAt}>{formatCommentTime(comment.createdAt)}{comment.updatedAt !== comment.createdAt ? " · 수정됨" : null}</time>
        <span className="comment-actions">
          {(memberViewer && viewerId === comment.authorId) || ((guestViewer || memberViewer) && comment.authorType === "GUEST") ? <>
            {canStillEdit(comment.createdAt) ? <button className="comment-action" type="button" onClick={() => onEdit(comment)}>수정</button> : null}
            <button className="comment-action comment-action-danger" type="button" onClick={() => onDelete(comment)}>삭제</button>
          </> : null}
          {moderatorViewer ? <button className="comment-action comment-action-danger" type="button" onClick={() => onDelete(comment)}>숨기기</button> : null}
          {guestViewer || (memberViewer && viewerId !== comment.authorId) ? <button className="comment-action" type="button" onClick={() => onReport(comment)}>신고</button> : null}
          {moderatorViewer ? (comment.likeCount ? <span>추천 {comment.likeCount}</span> : null)
            : <button className="comment-action" type="button" aria-pressed={memberViewer ? Boolean(comment.liked) : undefined} onClick={() => onLike(comment)}>추천{comment.likeCount ? ` ${comment.likeCount}` : ""}</button>}
          {canReply ? <button ref={replyButtonRef} className="comment-action" type="button" onClick={() => onReply(comment)} aria-expanded={isReplying} aria-controls={`reply-form-${comment.id}`}>답글</button> : null}
        </span>
      </div>
      {comment.parentCommentId ? <span className="publication-comment-reply-label">답글</span> : null}
      <p>{comment.body}</p>
      {managedComment?.id === comment.id ? (
        <CommentForm
          className="publication-comment-form-inline"
          label={manageMode === "delete" ? "비회원 댓글 삭제 확인" : comment.authorType === "GUEST" ? "비회원 댓글 수정" : "댓글 수정"}
          onSubmit={(event) => onSubmitManage(event, comment)}
          body={manageMode === "edit" ? { label: "댓글 내용", placeholder: "댓글을 입력하세요", value: editBody, onChange: onChangeEditBody } : undefined}
          password={comment.authorType === "GUEST" ? { label: "댓글 비밀번호", value: managePassword, onChange: onChangeManagePassword } : undefined}
          submitLabel={manageMode === "edit" ? "수정 저장" : "댓글 삭제"}
        >
          <button className="button button-soft" type="button" onClick={onCancelManage}>취소</button>
        </CommentForm>
      ) : null}
      {isReplying ? (
        <CommentForm
          id={`reply-form-${comment.id}`}
          className="publication-comment-form-inline"
          label="답글 작성"
          onSubmit={onSubmit}
          body={{ label: "답글", placeholder: "답글을 입력하세요", value: commentBody, onChange: onChangeBody, autoFocus: true }}
          password={guestViewer ? { label: "댓글 관리 비밀번호", value: guestPassword, onChange: onChangeGuestPassword } : undefined}
          submitLabel={commentSubmitting ? "등록 중..." : "답글 등록"}
        >
          <button className="button button-soft" type="button" onClick={onCancelReply}>취소</button>
        </CommentForm>
      ) : null}
      {below(comment)}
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
