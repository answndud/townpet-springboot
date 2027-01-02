import { createContext, Fragment, type ReactNode, useContext, useEffect, useId, useMemo, useRef, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import { BOARD_LINKS, BOARD_MENUS, type BoardLink } from "../features/community/boards";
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

/** A button that rolls its boards out below it: under the mouse on a computer, by a tap on a phone. */
function BoardMenu({ label, current, children }: { label: string; current: boolean; children: ReactNode }) {
  const { key } = useLocation();
  const id = useId();
  const menu = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const hovering = useRef(false);
  const [open, setOpen] = useState(false);
  const [openedAt, setOpenedAt] = useState(key);
  if (openedAt !== key) { setOpenedAt(key); setOpen(false); }
  useEffect(() => {
    if (!open) return;
    function keydown(event: KeyboardEvent) {
      if (event.key !== "Escape") return;
      if (menu.current?.contains(document.activeElement)) button.current?.focus();
      setOpen(false);
    }
    function outside(event: PointerEvent) { if (!menu.current?.contains(event.target as Node)) setOpen(false); }
    document.addEventListener("keydown", keydown);
    document.addEventListener("pointerdown", outside);
    return () => { document.removeEventListener("keydown", keydown); document.removeEventListener("pointerdown", outside); };
  }, [open]);
  return (
    <div ref={menu} className="board-menu"
      onPointerEnter={(event) => { if (event.pointerType === "mouse") { hovering.current = true; setOpen(true); } }}
      onPointerLeave={(event) => { if (event.pointerType === "mouse") { hovering.current = false; setOpen(false); } }}
      onBlur={(event) => { if (event.relatedTarget && !menu.current?.contains(event.relatedTarget)) setOpen(false); }}>
      {/* The mouse has opened it already, so a click must not close it again. */}
      <button ref={button} type="button" className={current ? "current" : undefined} aria-expanded={open} aria-controls={id} onClick={() => setOpen((shown) => hovering.current || !shown)}>{label}</button>
      {open ? <div id={id} className="board-menu-panel">{children}</div> : null}
    </div>
  );
}

export default function BoardNav() {
  const { pathname, search } = useLocation();
  const { board } = useContext(CurrentBoard);
  const row = useRef<HTMLDivElement>(null);
  const [path, query] = (board ?? `${pathname}${search}`).split("?");
  const params = new URLSearchParams(query);
  const popular = params.get("view") === "popular";
  const isCurrent = ({ href, covers: others = [] }: BoardLink) => {
    if (href === "/") return path === "/" && !popular;
    if (href === "/?view=popular") return (path === "/" && popular) || covers(path, "/best");
    const [base, own] = href.split("?");
    if (base === "/reviews") return path === base && (params.get("kind") ?? "") === (new URLSearchParams(own).get("kind") ?? "");
    return [href, ...others].some((covered) => covers(path, covered));
  };

  // On a phone the row scrolls sideways, so bring the current board into the visible part.
  useEffect(() => {
    const current = row.current?.querySelector<HTMLElement>("[aria-current]");
    if (row.current && current) row.current.scrollLeft = current.offsetLeft - (row.current.clientWidth - current.offsetWidth) / 2;
  }, [path, popular]);

  const render = (link: BoardLink) => (
    <Link key={link.href} to={link.href} aria-current={isCurrent(link) ? "page" : undefined}
      onMouseEnter={() => preloadRoute(link.href)} onFocus={() => preloadRoute(link.href)}>{link.label}</Link>
  );
  return (
    <div className="board-nav-band">
      <nav className="board-nav" aria-label="게시판">
        <div ref={row} className="board-nav-row">
          {BOARD_LINKS.map((group, index) => <Fragment key={group[0].href}>{index ? <span className="board-nav-divider" aria-hidden="true" /> : null}{group.map(render)}</Fragment>)}
        </div>
        <span className="board-nav-divider" aria-hidden="true" />
        {BOARD_MENUS.map(({ label, links }) => <BoardMenu key={label} label={label} current={links.some(isCurrent)}>{links.map(render)}</BoardMenu>)}
      </nav>
    </div>
  );
}
