import { DateInput } from "../../components/Fields";
import { FormEvent, useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { publicationApi, type FeedItem } from "../../api/client";
import BoardPage, { BoardHeading, ListState } from "../../components/BoardPage";
import { PostRows } from "../../components/PostRows";
import { isAbortError } from "../../hooks/useAbortableRequest";

export default function SearchPage(_props: { guest?: boolean }) {
  const [params, setParams] = useSearchParams();
  const urlQuery = params.get("q") ?? "";
  const urlFrom = params.get("from") ?? "";
  const urlTo = params.get("to") ?? "";
  const [query, setQuery] = useState(urlQuery);
  const [from, setFrom] = useState(urlFrom);
  const [to, setTo] = useState(urlTo);
  const [items, setItems] = useState<FeedItem[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const hasSearch = Boolean(urlQuery || urlFrom || urlTo);

  useEffect(() => {
    setQuery(urlQuery);
    setFrom(urlFrom);
    setTo(urlTo);
    const controller = new AbortController();
    if (!urlQuery && !urlFrom && !urlTo) {
      setItems([]);
      setError(null);
      setLoading(false);
      return () => controller.abort();
    }
    setError(null);
    setLoading(true);
    publicationApi.feed({ query: urlQuery, from: urlFrom, to: urlTo, signal: controller.signal })
      .then((page) => setItems(page.items))
      .catch((requestError: unknown) => {
        if (isAbortError(requestError)) return;
        if (!controller.signal.aborted) setError("검색하지 못했습니다.");
      })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [urlFrom, urlQuery, urlTo]);

  function submit(event: FormEvent) {
    event.preventDefault();
    const next = Object.fromEntries(Object.entries({ q: query.trim(), from, to }).filter(([, value]) => value));
    setParams(next);
  }
  return (
    <BoardPage>
      <BoardHeading title="글 검색" />
      <form aria-label="글 검색" className="filter-form search-form" onSubmit={submit}>
        <label className="filter-wide">검색어<input type="search" value={query} onChange={(event) => setQuery(event.target.value)} /></label>
        <label>시작일<DateInput type="date" value={from} onChange={(event) => setFrom(event.target.value)} /></label>
        <label>종료일<DateInput type="date" value={to} onChange={(event) => setTo(event.target.value)} /></label>
        <button className="button button-primary" type="submit">검색</button>
      </form>
      {hasSearch ? (
        <section className="ruled-list" aria-label="검색 결과" aria-busy={loading}>
          <ListState loading={loading} loadingText="검색 중..." error={error} empty={items.length ? null : "검색 결과가 없습니다. 다른 단어나 기간으로 찾아보세요."}>
            <PostRows items={items} label="검색 결과 목록" />
          </ListState>
        </section>
      ) : null}
    </BoardPage>
  );
}
