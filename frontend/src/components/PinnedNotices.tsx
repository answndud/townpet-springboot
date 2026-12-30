import { useState } from "react";
import { Link, useLocation } from "react-router-dom";
import { noticeApi, type Notice } from "../api/client";
import { useAbortableRequest } from "../hooks/useAbortableRequest";

const LIST_PAGES = /^\/(?:|best|boards\/[^/]+|animals\/[^/]+(?:\/[^/]+)?|lounges\/breeds\/[^/]+|marketplace|gatherings|care|lost-found|volunteer|hospital-reviews|guides)\/?$/;

/** Loaded on the first board and kept while moving between boards. Without notices, or when they cannot be loaded, nothing is shown. */
export default function PinnedNotices() {
  const { pathname } = useLocation();
  const onList = LIST_PAGES.test(pathname);
  const [wanted, setWanted] = useState(onList);
  if (onList && !wanted) setWanted(true);
  const { data } = useAbortableRequest<Notice[]>((signal) => wanted ? noticeApi.list(signal, true) : Promise.resolve([]), [wanted]);
  if (!onList || !Array.isArray(data) || !data.length) return null;
  return (
    <aside className="pinned-notices" aria-label="공지">
      <ul>{data.map((notice) => <li key={notice.id}><strong>공지</strong><Link to={`/notices/${notice.id}`}>{notice.title}</Link></li>)}</ul>
    </aside>
  );
}
