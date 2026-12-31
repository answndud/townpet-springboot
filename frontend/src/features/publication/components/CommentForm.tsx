import type { FormEvent, ReactNode } from "react";

const MAX_LENGTH = 5000;
const SHOW_LENGTH_FROM = 4500;

type Field = { label: string; value: string; onChange: (value: string) => void };

/** One shape for a new comment, a reply, an edit and a guest's delete. `password` is for guests, and a delete has no `body`. */
export function CommentForm({ id, label, className = "", body, password, submitLabel, disabled = false, onSubmit, header, children }: {
  id?: string; label: string; className?: string; body?: Field & { placeholder: string; autoFocus?: boolean }; password?: Field; submitLabel: string; disabled?: boolean; onSubmit: (event: FormEvent<HTMLFormElement>) => void; header?: ReactNode; children?: ReactNode;
}) {
  return (
    <form id={id} className={`publication-comment-form ${className}`} aria-label={label} onSubmit={onSubmit} noValidate>
      {header}
      {body ? <textarea aria-label={body.label} placeholder={body.placeholder} rows={2} maxLength={MAX_LENGTH} value={body.value} autoFocus={body.autoFocus} onChange={(event) => body.onChange(event.target.value)} /> : null}
      <div className="publication-comment-submit">
        {password ? <>
          <input aria-label={password.label} placeholder="비밀번호 8자 이상" type="password" minLength={8} maxLength={72} autoComplete="current-password" value={password.value} onChange={(event) => password.onChange(event.target.value)} />
          {body ? <span className="field-help comment-password-help">수정·삭제할 때 필요해요</span> : null}
        </> : null}
        {body && body.value.length > SHOW_LENGTH_FROM ? <span className="field-help">{body.value.length.toLocaleString()}/{MAX_LENGTH.toLocaleString()}</span> : null}
        <span className="comment-form-buttons">
          {children}
          <button className="button button-primary" type="submit" disabled={disabled}>{submitLabel}</button>
        </span>
      </div>
    </form>
  );
}
