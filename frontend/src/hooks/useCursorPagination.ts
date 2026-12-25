import { useEffect, useRef, useState } from "react";
import { ApiError, STORED_CURSORS_PREFIX } from "../api/client";

export type CursorPage<T> = {
  items: T[];
  page: { nextCursor: string | null; hasNext: boolean };
};

type CursorPageResponse<T> = {
  items?: T[];
  page?: { nextCursor?: string | null; hasNext?: boolean };
};

type CursorCache<T> = {
  pages: Map<number, CursorPage<T>>;
  cursors: Map<number, string | null>;
};

/** Remembers where each page starts for this tab, so that opening page 50 again takes one request. */
function readCursors(queryKey: string): [number, string][] {
  try {
    const stored: unknown = JSON.parse(sessionStorage.getItem(STORED_CURSORS_PREFIX + queryKey) ?? "[]");
    return Array.isArray(stored) ? stored.filter((entry) => Array.isArray(entry) && typeof entry[0] === "number" && typeof entry[1] === "string") as [number, string][] : [];
  } catch {
    return [];
  }
}

function writeCursors(queryKey: string, cursors: Map<number, string | null>) {
  try {
    sessionStorage.setItem(STORED_CURSORS_PREFIX + queryKey, JSON.stringify([...cursors].filter(([, cursor]) => cursor)));
  } catch {
    // Without storage the pages are walked from the start again.
  }
}

function firstPageCursor(): [number, string | null] {
  return [1, null];
}

type CursorPaginationOptions<T> = {
  enabled?: boolean;
  page: number;
  pageSize: number;
  queryKey: string;
  fetchPage: (cursor: string | undefined, signal: AbortSignal) => Promise<CursorPageResponse<T>>;
};

function normalizePage<T>(response: CursorPageResponse<T>): CursorPage<T> {
  const page = response.page ?? {};
  const hasNext = page.hasNext === true;
  return {
    items: Array.isArray(response.items) ? response.items : [],
    page: {
      nextCursor: page.nextCursor ?? null,
      hasNext,
    },
  };
}

export function useCursorPagination<T>({ enabled = true, page, pageSize, queryKey, fetchPage }: CursorPaginationOptions<T>) {
  const caches = useRef(new Map<string, CursorCache<T>>());
  const fetchPageRef = useRef(fetchPage);
  fetchPageRef.current = fetchPage;
  const [result, setResult] = useState<{
    items: T[];
    loading: boolean;
    error: string | null;
    hasNext: boolean;
  }>({ items: [], loading: true, error: null, hasNext: false });

  useEffect(() => {
    if (!enabled) {
      setResult({ items: [], loading: false, error: null, hasNext: false });
      return;
    }
    const controller = new AbortController();
    const cache: CursorCache<T> = caches.current.get(queryKey) ?? {
      pages: new Map<number, CursorPage<T>>(),
      cursors: new Map<number, string | null>([firstPageCursor(), ...readCursors(queryKey)]),
    };
    caches.current.set(queryKey, cache);
    const targetPage = Math.max(1, page);
    const cached = cache.pages.get(targetPage);
    if (cached) {
      setResult({ items: cached.items, loading: false, error: null, hasNext: cached.page.hasNext });
      return () => controller.abort();
    }

    let active = true;
    setResult({ items: [], loading: true, error: null, hasNext: false });
    void (async () => {
      try {
        let startPage = 1;
        for (const [knownPage, knownCursor] of cache.cursors) {
          if (knownCursor && knownPage <= targetPage && knownPage > startPage) startPage = knownPage;
        }
        let cursor = cache.cursors.get(startPage) ?? null;
        let currentPage: CursorPage<T> | null = null;
        for (let requestedPage = startPage; requestedPage <= targetPage; requestedPage += 1) {
          if (cache.pages.has(requestedPage)) {
            currentPage = cache.pages.get(requestedPage) ?? null;
            cursor = cache.cursors.get(requestedPage + 1) ?? null;
            continue;
          }
          let response: CursorPageResponse<T>;
          try {
            response = await fetchPageRef.current(cursor ?? undefined, controller.signal);
          } catch (error) {
            // The server no longer accepts a remembered cursor: forget them and walk from the start.
            if (!(error instanceof ApiError && error.status === 400 && cursor && requestedPage === startPage)) throw error;
            cache.cursors = new Map([firstPageCursor()]);
            cache.pages.clear();
            cursor = null;
            startPage = 1;
            requestedPage = 0;
            continue;
          }
          currentPage = normalizePage(response);
          cache.pages.set(requestedPage, currentPage);
          cache.cursors.set(requestedPage + 1, currentPage.page.nextCursor);
          writeCursors(queryKey, cache.cursors);
          cursor = currentPage.page.nextCursor;
          if (!currentPage.page.hasNext && requestedPage < targetPage) break;
        }
        if (!active || controller.signal.aborted) return;
        if (!currentPage || !cache.pages.has(targetPage)) {
          setResult({ items: [], loading: false, error: "요청한 페이지를 찾을 수 없습니다.", hasNext: false });
          return;
        }
        setResult({ items: currentPage.items, loading: false, error: null, hasNext: currentPage.page.hasNext });
      } catch (error) {
        if (!active || controller.signal.aborted) return;
        setResult((current) => ({ ...current, loading: false, error: error instanceof Error ? error.message : "게시글을 불러오지 못했습니다." }));
      }
    })();

    return () => {
      active = false;
      controller.abort();
    };
  }, [enabled, page, pageSize, queryKey]);

  return result;
}
