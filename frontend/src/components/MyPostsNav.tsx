import { useLayoutEffect, useRef } from "react";
import { Link } from "react-router-dom";

const PAGES = [["/my-posts", "내가 쓴 글"], ["/my-activity", "거래·모임 등"], ["/my-activity?joined=true", "신청·참여"], ["/saved", "저장한 글"], ["/following", "팔로우"], ["/my-posts?deleted=true", "지운 글"]] as const;

export default function MyPostsNav({ current }: { current: (typeof PAGES)[number][0] }) {
  const row = useRef<HTMLElement>(null);
  // On a phone the menu is wider than the screen, so the current page is brought into sight.
  useLayoutEffect(() => {
    const link = row.current?.querySelector<HTMLElement>("[aria-current]");
    if (row.current && link) row.current.scrollLeft = link.offsetLeft - (row.current.clientWidth - link.offsetWidth) / 2;
  }, [current]);
  return (
    <div className="list-toolbar">
      <nav className="scroll-tabs" ref={row} aria-label="내 글 메뉴">
        {PAGES.map(([path, label]) => <Link key={path} to={path} aria-current={path === current ? "page" : undefined}>{label}</Link>)}
      </nav>
    </div>
  );
}
