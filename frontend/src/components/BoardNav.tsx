import { createContext, type ReactNode, useContext, useEffect, useMemo, useRef, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import { BOARD_LINKS, type BoardLink } from "../features/community/boards";
import { preloadRoute } from "../routePreload";

const CurrentBoard = createContext<{ board: string | null; setBoard: (board: string | null) => void }>({ board: null, setBoard: () => undefined });

export function CurrentBoardProvider({ children }: { children: ReactNode }) {
  const [board, setBoard] = useState<string | null>(null);
  const value = useMemo(() => ({ board, setBoard }), [board]);
  return <CurrentBoard.Provider value={value}>{children}</CurrentBoard.Provider>;
}

/** Marks the board a page belongs to when its own address does not say so, as with a post. */
export function useCurrentBoard(board: string | null) {
  const { setBoard } = useContext(CurrentBoard);
  useEffect(() => {
    setBoard(board);
    return () => setBoard(null);
  }, [board, setBoard]);
}

function covers(path: string, base: string) {
  return path === base || path.startsWith(`${base}/`);
}

export default function BoardNav() {
  const { pathname, search } = useLocation();
  const { board } = useContext(CurrentBoard);
  const nav = useRef<HTMLElement>(null);
  const path = board ?? pathname;
  const popular = new URLSearchParams(search).get("view") === "popular";
  const isCurrent = ({ href, covers: others = [] }: BoardLink) => {
    if (href === "/") return path === "/" && !popular;
    if (href === "/?view=popular") return (path === "/" && popular) || covers(path, "/best");
    return [href, ...others].some((base) => covers(path, base));
  };

  // On a phone the row scrolls sideways, so bring the current board into the visible part.
  useEffect(() => {
    const row = nav.current;
    const current = row?.querySelector<HTMLElement>("[aria-current]");
    if (row && current) row.scrollLeft = current.offsetLeft - (row.clientWidth - current.offsetWidth) / 2;
  }, [path, popular]);

  const render = (link: BoardLink) => (
    <Link key={link.href} to={link.href} aria-current={isCurrent(link) ? "page" : undefined}
      onMouseEnter={() => preloadRoute(link.href)} onFocus={() => preloadRoute(link.href)}>{link.label}</Link>
  );
  return (
    <div className="board-nav-band">
      <nav ref={nav} className="board-nav" aria-label="게시판">
        {BOARD_LINKS.main.map(render)}
        <span className="board-nav-divider" aria-hidden="true" />
        {BOARD_LINKS.otherAnimals.map(render)}
      </nav>
    </div>
  );
}
