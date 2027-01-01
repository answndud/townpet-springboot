import type { FormEventHandler, ReactNode } from "react";
import { Link } from "react-router-dom";
import { postingRulesApi } from "../api/client";
import { useAbortableRequest } from "../hooks/useAbortableRequest";
import { WRITING_OFF } from "../utils/postingError";
import PageState from "./PageState";

export default function FormPage({ title, note, children }: { title: string; note?: ReactNode; children: ReactNode }) {
  return <main className="page form-page"><header className="form-heading"><h1>{title}</h1>{note ? <p>{note}</p> : null}</header>{children}</main>;
}

/** A form for members' posts. It says so up front when a moderator has stopped writing; a failed lookup leaves the form open, because the server refuses anyway. */
export function MemberFormPage(props: { title: string; note?: ReactNode; children: ReactNode }) {
  const { data } = useAbortableRequest((signal) => postingRulesApi.get(signal), []);
  if (data?.memberWriting === false) return <PageState title={props.title} message={WRITING_OFF} />;
  return <FormPage {...props} />;
}

export function BoardForm({ label, onSubmit, error, cancelHref, onCancel, submitLabel, pendingLabel, pending, disabled = false, noValidate = false, children }: {
  label?: string; onSubmit: FormEventHandler<HTMLFormElement>; error?: ReactNode; cancelHref?: string; onCancel?: () => void; submitLabel: string; pendingLabel: string; pending: boolean; disabled?: boolean; noValidate?: boolean; children: ReactNode;
}) {
  return (
    <form className="board-form" aria-label={label} onSubmit={onSubmit} noValidate={noValidate}>
      {children}
      {error ? <p className="form-error" role="alert">{error}</p> : null}
      <div className="form-buttons">
        {cancelHref ? <Link className="button button-soft" to={cancelHref} onClick={onCancel}>취소</Link> : null}
        <button className="button button-primary" type="submit" disabled={pending || disabled}>{pending ? pendingLabel : submitLabel}</button>
      </div>
    </form>
  );
}
