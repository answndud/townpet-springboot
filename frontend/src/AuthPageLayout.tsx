import type { ReactNode } from "react";

export default function AuthPageLayout({ title, description, children }: { title: string; description?: string; children: ReactNode }) {
  return (
    <main className="page auth-page">
      <header className="form-heading"><h1>{title}</h1>{description ? <p>{description}</p> : null}</header>
      {children}
    </main>
  );
}
