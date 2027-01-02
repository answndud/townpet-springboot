import { Link } from "react-router-dom";
import { REVIEW_KINDS, reviewPath } from "./boards";

/** The kinds of review above their lists. `current` is a type, or null for all of them. */
export default function ReviewTabs({ current }: { current: string | null }) {
  return (
    <div className="list-toolbar">
      <nav aria-label="리뷰 종류">
        <Link to="/reviews" aria-current={current === null ? "page" : undefined}>전체</Link>
        {REVIEW_KINDS.map(({ type, label }) => <Link key={type} to={reviewPath(type)} aria-current={current === type ? "page" : undefined}>{label}</Link>)}
      </nav>
    </div>
  );
}
