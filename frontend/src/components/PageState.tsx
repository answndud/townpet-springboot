import type { ReactNode } from "react";

/** A page that has nothing to show yet, or cannot show what was asked for. */
export default function PageState({ title, message, loading = false, children }: { title?: string; message?: string; loading?: boolean; children?: ReactNode }) {
  if (loading) return <main className="page"><p className="list-state" role="status">{message}</p></main>;
  return (
    <main className="page page-state">
      {title ? <h1>{title}</h1> : null}
      {message ? <p role={title ? undefined : "alert"}>{message}</p> : null}
      {children ? <div className="post-actions post-actions-start">{children}</div> : null}
    </main>
  );
}
