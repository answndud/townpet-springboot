import type { FormEventHandler, MouseEvent, ReactNode } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { postingRulesApi } from "../api/client";
import { useAbortableRequest } from "../hooks/useAbortableRequest";
import { WRITING_OFF } from "../utils/postingError";
import PageState from "./PageState";

type FormPageProps = { title: string; note?: ReactNode; /** For the post editor, which needs the whole page. */ wide?: boolean; children: ReactNode };

export default function FormPage({ title, note, wide = false, children }: FormPageProps) {
  return <main className={wide ? "page form-page" : "page form-page narrow-page"}><header className="form-heading"><h1>{title}</h1>{note ? <p>{note}</p> : null}</header>{children}</main>;
}

/** A form for members' posts. It says so up front when a moderator has stopped writing; a failed lookup leaves the form open, because the server refuses anyway. */
export function MemberFormPage(props: FormPageProps) {
  const { data } = useAbortableRequest((signal) => postingRulesApi.get(signal), []);
  if (data?.memberWriting === false) return <PageState title={props.title} message={WRITING_OFF} />;
  return <FormPage {...props} />;
}

export function BoardForm({ label, onSubmit, error, cancelHref, onCancel, submitLabel, pendingLabel, pending, disabled = false, noValidate = false, children }: {
  label?: string; onSubmit: FormEventHandler<HTMLFormElement>; error?: ReactNode; cancelHref?: string; onCancel?: () => void; submitLabel: string; pendingLabel: string; pending: boolean; disabled?: boolean; noValidate?: boolean; children: ReactNode;
}) {
  const navigate = useNavigate();
  const { pathname } = useLocation();
  /** A new post was opened from some list, with its filters and page; the router counts the pages before this one. */
  function cancel(event: MouseEvent) {
    onCancel?.();
    if (!pathname.endsWith("/new") || !(window.history.state?.idx > 0)) return;
    event.preventDefault();
    navigate(-1);
  }
  return (
    <form className="board-form" aria-label={label} onSubmit={onSubmit} noValidate={noValidate}>
      {children}
      {error ? <p className="form-error" role="alert">{error}</p> : null}
      <div className="form-buttons">
        {cancelHref ? <Link className="button button-soft" to={cancelHref} onClick={cancel}>취소</Link> : null}
        <button className="button button-primary" type="submit" disabled={pending || disabled}>{pending ? pendingLabel : submitLabel}</button>
      </div>
    </form>
  );
}
