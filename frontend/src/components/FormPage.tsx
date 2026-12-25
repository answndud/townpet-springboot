import type { FormEventHandler, ReactNode } from "react";
import { Link } from "react-router-dom";

export default function FormPage({ title, note, children }: { title: string; note?: ReactNode; children: ReactNode }) {
  return <main className="page form-page"><header className="form-heading"><h1>{title}</h1>{note ? <p>{note}</p> : null}</header>{children}</main>;
}

export function BoardForm({ label, onSubmit, error, cancelHref, submitLabel, pendingLabel, pending, disabled = false, noValidate = false, children }: {
  label?: string; onSubmit: FormEventHandler<HTMLFormElement>; error?: ReactNode; cancelHref?: string; submitLabel: string; pendingLabel: string; pending: boolean; disabled?: boolean; noValidate?: boolean; children: ReactNode;
}) {
  return (
    <form className="board-form" aria-label={label} onSubmit={onSubmit} noValidate={noValidate}>
      {children}
      {error ? <p className="form-error" role="alert">{error}</p> : null}
      <div className="form-buttons">
        {cancelHref ? <Link className="button button-soft" to={cancelHref}>취소</Link> : null}
        <button className="button button-primary" type="submit" disabled={pending || disabled}>{pending ? pendingLabel : submitLabel}</button>
      </div>
    </form>
  );
}
