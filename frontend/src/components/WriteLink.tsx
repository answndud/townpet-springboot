import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";

/** The write button of a board. Visitors go to `guestTo`, or are told before the click that this board needs a login. */
export default function WriteLink({ to, guestTo, guestLabel = "로그인하고 글쓰기", children }: { to: string; guestTo?: string; guestLabel?: string; children: ReactNode }) {
  const { member, status } = useAuth();
  if (member?.role === "MODERATOR") return null;
  if (status === "loading") return <span className="button button-primary" aria-hidden="true" style={{ visibility: "hidden" }}>{children}</span>;
  if (status !== "anonymous") return <Link className="button button-primary" to={to}>{children}</Link>;
  return <Link className="button button-primary" to={guestTo ?? `/login?next=${encodeURIComponent(to)}`}>{guestTo ? children : guestLabel}</Link>;
}
