import { useEffect, useState, type ReactNode } from "react";
import { useAbortableRequest } from "./useAbortableRequest";

type Page<T> = { items: T[]; nextCursor: string | null };

/** A list that grows with a "더 보기" button. The dependencies decide when it starts over. */
export function useLoadMore<T>(fetchPage: (cursor: string | null, signal?: AbortSignal) => Promise<Page<T>>, dependencies: readonly unknown[]) {
  const { data, error, loading, retry } = useAbortableRequest((signal) => fetchPage(null, signal), dependencies);
  const [added, setAdded] = useState<{ to: Page<T> | null; items: T[]; cursor: string | null; state: "idle" | "loading" | "failed" }>({ to: null, items: [], cursor: null, state: "idle" });
  useEffect(() => setAdded({ to: data, items: [], cursor: data?.nextCursor ?? null, state: "idle" }), [data]);
  const current = added.to === data;
  async function loadMore() {
    if (!current || !added.cursor || added.state === "loading") return;
    const asked = added;
    setAdded({ ...asked, state: "loading" });
    let next: typeof added;
    try {
      const page = await fetchPage(asked.cursor);
      next = { to: asked.to, items: [...asked.items, ...page.items], cursor: page.nextCursor, state: "idle" };
    } catch { next = { ...asked, state: "failed" }; }
    // The list may have started over while this page was on its way.
    setAdded((latest) => latest.to === asked.to ? next : latest);
  }
  const more: ReactNode = loading || !current || !added.cursor ? null : (
    <>
      {added.state === "failed" ? <p className="list-state" role="alert">더 불러오지 못했습니다.</p> : null}
      <p className="list-more"><button className="button button-soft" type="button" disabled={added.state === "loading"} onClick={() => void loadMore()}>{added.state === "loading" ? "불러오는 중..." : "더 보기"}</button></p>
    </>
  );
  return { items: [...(data?.items ?? []), ...(current ? added.items : [])], error, loading, retry, more };
}
