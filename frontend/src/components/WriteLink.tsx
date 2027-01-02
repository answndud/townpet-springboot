import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";

/** The write button of a board. Visitors go to `guestTo`, or log in first and then come back to write. */
export default function WriteLink({ to, guestTo, children }: { to: string; guestTo?: string; children: ReactNode }) {
  const { member, status } = useAuth();
  if (member?.role === "MODERATOR") return null;
  if (status === "loading") return <span className="button button-primary" aria-hidden="true" style={{ visibility: "hidden" }}>{children}</span>;
  if (status !== "anonymous") return <Link className="button button-primary" to={to}>{children}</Link>;
  return <Link className="button button-primary" to={guestTo ?? `/login?next=${encodeURIComponent(to)}`}>{children}</Link>;
}
