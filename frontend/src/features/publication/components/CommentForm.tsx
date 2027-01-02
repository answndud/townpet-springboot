import { useRef, useState, type FormEvent, type ReactNode } from "react";
import { missingField } from "../../../utils/missingField";

const MAX_LENGTH = 5000;
const SHOW_LENGTH_FROM = 4500;

type Field = { label: string; value: string; onChange: (value: string) => void };

/** One shape for a new comment, a reply, an edit and a guest's delete. `password` is for guests, and a delete has no `body`. */
export function CommentForm({ id, label, className = "", body, password, submitLabel, onSubmit, header, children }: {
  id?: string; label: string; className?: string; body?: Field & { placeholder: string; autoFocus?: boolean }; password?: Field; submitLabel: string; onSubmit: (event: FormEvent<HTMLFormElement>) => Promise<void>; header?: ReactNode; children?: ReactNode;
}) {
  const [missing, setMissing] = useState<string | null>(null);
  const [sending, setSending] = useState(false);
  // The button is switched off only after the next render, which two quick presses can come before.
  const sent = useRef(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (sent.current) return;
    const problem = missingField(event.currentTarget);
    setMissing(problem);
    if (problem) return;
    sent.current = true;
    setSending(true);
    await onSubmit(event);
    sent.current = false;
    setSending(false);
  }

  const passwordInput = password ? <input required aria-label={password.label} placeholder="비밀번호 8자 이상" type="password" minLength={8} maxLength={72} autoComplete="current-password" value={password.value} onChange={(event) => password.onChange(event.target.value)} /> : null;

  return (
    <form id={id} className={`publication-comment-form ${className}`} aria-label={label} onSubmit={submit} noValidate>
      {header}
      {/* A password is not part of the text, so it stands above the box and not in it. */}
      {body && password ? <div className="comment-guest">{passwordInput}<span className="field-help">수정·삭제할 때 필요해요</span></div> : null}
      <div className={body ? "comment-box" : undefined}>
      {body ? <textarea required aria-label={body.label} placeholder={body.placeholder} rows={2} maxLength={MAX_LENGTH} value={body.value} autoFocus={body.autoFocus} onChange={(event) => body.onChange(event.target.value)} /> : null}
      <div className="publication-comment-submit">
        {body ? null : passwordInput}
        {body && body.value.length > SHOW_LENGTH_FROM ? <span className="field-help">{body.value.length.toLocaleString()}/{MAX_LENGTH.toLocaleString()}</span> : null}
        <span className="comment-form-buttons">
          {children}
          <button className="button button-primary" type="submit" disabled={sending}>{submitLabel}</button>
        </span>
      </div>
      </div>
      {missing ? <p className="form-error" role="alert">{missing}</p> : null}
    </form>
  );
}
