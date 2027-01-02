import { useEffect, useLayoutEffect, useRef } from "react";
import { useLocation, useNavigationType } from "react-router-dom";

const LATE_CONTENT_MS = 4_000;

/**
 * Puts "back" where the reader left the page. The browser tries this too, but gives up when the
 * list is still loading and the page is too short at that moment.
 */
export function useKeptScroll() {
  const { key, pathname, hash } = useLocation();
  const type = useNavigationType();
  const positions = useRef(new Map<string, number>());
  const current = useRef(key);
  const shownPath = useRef(pathname);
  // While a page is being left or put back, its scroll events do not tell where the reader was.
  const moving = useRef(false);

  useEffect(() => {
    const remember = () => { if (!moving.current) positions.current.set(current.current, window.scrollY); };
    const leave = () => { moving.current = true; };
    window.addEventListener("scroll", remember, { passive: true });
    window.addEventListener("popstate", leave);
    return () => {
      window.removeEventListener("scroll", remember);
      window.removeEventListener("popstate", leave);
    };
  }, []);

  useLayoutEffect(() => {
    const otherPage = shownPath.current !== pathname;
    current.current = key;
    shownPath.current = pathname;
    moving.current = false;
    if (type !== "POP") {
      if (otherPage && !hash && window.scrollY > 0) window.scrollTo(0, 0);
      return;
    }
    const target = positions.current.get(key);
    if (!target || typeof ResizeObserver === "undefined") return;
    moving.current = true;
    const restore = () => window.scrollTo(0, target);
    const grown = new ResizeObserver(restore);
    const stop = () => {
      grown.disconnect();
      window.clearTimeout(timer);
      READER_MOVES.forEach((name) => window.removeEventListener(name, stop));
      moving.current = false;
    };
    const timer = window.setTimeout(stop, LATE_CONTENT_MS);
    READER_MOVES.forEach((name) => window.addEventListener(name, stop, { passive: true }));
    restore();
    grown.observe(document.body);
    return stop;
  }, [key]); // eslint-disable-line react-hooks/exhaustive-deps -- once per entry of the history
}

const READER_MOVES = ["wheel", "touchstart", "pointerdown", "keydown"] as const;
