import { Link, useSearchParams } from "react-router-dom";
import { lostFoundApi, publicationApi, type FeedItem, type LostFoundAlert, type PopularFeedItem, type PopularFeedPage } from "./api/client";
import BoardSidebar from "./components/BoardSidebar";
import CursorPagination from "./components/CursorPagination";
import { CommentCount, PostRows, SectionHeading } from "./components/PostRows";
import { boardLabel } from "./features/community/boards";
import LostFoundRows from "./features/lostfound/LostFoundRows";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { useCursorPagination } from "./hooks/useCursorPagination";
import { formatListTime } from "./utils/date";

const TYPE_TABS = [
  ["", "전체"],
  ["FREE_BOARD", "자유"],
  ["QA_QUESTION", "질문"],
  ["PET_SHOWCASE", "자랑"],
  ["PRODUCT_REVIEW", "용품 후기"],
] as const;

const SEARCH_FIELD_TABS = [
  ["ALL", "제목+내용"],
  ["TITLE", "제목"],
  ["BODY", "내용"],
] as const;

type SearchField = (typeof SEARCH_FIELD_TABS)[number][0];

function PopularRows({ items, withDetails = false }: { items: PopularFeedItem[]; withDetails?: boolean }) {
  return (
    <ul className={withDetails ? "popular-rows" : "popular-rows two-columns"} aria-label="인기글 목록">
      {items.map((item) => (
        <li key={item.id}>
          <span className="popular-board">{boardLabel(item)}</span>
          <span className="popular-title"><Link to={`/posts/${item.id}`}>{item.title}</Link><CommentCount count={item.commentCount} /></span>
          {withDetails ? <span className="popular-meta">추천 {item.recommendationCount}<time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time></span> : null}
        </li>
      ))}
    </ul>
  );
}

/** What the front page shows above the newest posts. */
function HomeHighlights() {
  const popular = useAbortableRequest<PopularFeedPage>((signal) => publicationApi.popular({ limit: 10, signal }), []);
  const lost = useAbortableRequest<LostFoundAlert[]>((signal) => lostFoundApi.list({ limit: 3, signal }), []);
  const popularItems = popular.data?.items ?? [];
  const alerts = Array.isArray(lost.data) ? lost.data : [];
  return (
    <>
      {popular.loading || popular.error || popularItems.length ? (
        <section className="home-popular" aria-busy={popular.loading}>
          <SectionHeading title="인기글" href="/?view=popular" />
          {popular.error ? <p className="list-state" role="alert">인기글을 불러오지 못했습니다.</p> : <PopularRows items={popularItems} />}
        </section>
      ) : null}
      {alerts.length ? (
        <section>
          <SectionHeading title="찾습니다" href="/lost-found" more="모두 보기" />
          <LostFoundRows alerts={alerts} />
        </section>
      ) : null}
    </>
  );
}

export default function HomeFeedPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const query = searchParams.get("q") ?? "";
  const searchField: SearchField = SEARCH_FIELD_TABS.find(([field]) => field === searchParams.get("searchField"))?.[0] ?? "ALL";
  const popularView = searchParams.get("view") === "popular" && !query;
  const type = query ? "" : TYPE_TABS.find(([code]) => code === searchParams.get("type"))?.[0] ?? "";
  const page = Math.max(1, Number(searchParams.get("page") ?? "1") || 1);
  const latest = useCursorPagination<FeedItem>({
    enabled: !popularView,
    page,
    pageSize: 20,
    queryKey: `latest|${query}|${searchField}|${type}`,
    fetchPage: (cursor, signal) => publicationApi.feed({ cursor, query, searchField, type: type || undefined, signal }),
  });
  const popular = useCursorPagination<PopularFeedItem>({
    enabled: popularView,
    page,
    pageSize: 20,
    queryKey: "popular",
    fetchPage: (cursor, signal) => publicationApi.popular({ cursor, signal }),
  });
  const feed = popularView ? popular : latest;

  function change(changes: Record<string, string>) {
    const next = new URLSearchParams(searchParams);
    next.delete("page");
    for (const [key, value] of Object.entries(changes)) {
      if (value) next.set(key, value); else next.delete(key);
    }
    setSearchParams(next);
  }

  const title = query ? `‘${query}’ 검색 결과` : popularView ? "인기글" : "전체 글";
  const showHighlights = !popularView && !query && page === 1;
  return (
    <main className="page board-layout home-page">
      <div className="board-main">
        <h1 className={query || popularView ? undefined : "visually-hidden"}>{title}</h1>
        {showHighlights ? <HomeHighlights /> : null}
        <section aria-busy={feed.loading}>
          {popularView ? null : (
            <div className="list-toolbar">
              {query ? null : <h2>최신글</h2>}
              <div role="group" aria-label={query ? "검색 위치" : "글 종류"}>
                {query
                  ? SEARCH_FIELD_TABS.map(([field, label]) => <button key={field} type="button" aria-pressed={field === searchField} onClick={() => change({ searchField: field === "ALL" ? "" : field })}>{label}</button>)
                  : TYPE_TABS.map(([code, label]) => <button key={label} type="button" aria-pressed={code === type} onClick={() => change({ type: code })}>{label}</button>)}
              </div>
            </div>
          )}
          {feed.error ? <p className="list-state" role="alert">글을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.</p>
            : feed.loading ? <p className="list-state" role="status">글을 불러오는 중...</p>
              : !feed.items.length ? <p className="list-state">{query ? "검색 결과가 없습니다. 다른 단어로 찾아보세요." : "아직 글이 없습니다. 첫 글을 남겨보세요."}</p>
                : popularView ? <PopularRows items={popular.items} withDetails /> : <PostRows items={latest.items} label={query ? "검색 결과" : "최신글 목록"} />}
          {!feed.loading && !feed.error && feed.items.length ? <CursorPagination page={page} hasPrevious={page > 1} hasNext={feed.hasNext} disabled={feed.loading} onPageChange={(next) => {
            const params = new URLSearchParams(searchParams);
            if (next <= 1) params.delete("page"); else params.set("page", String(next));
            setSearchParams(params);
          }} /> : null}
        </section>
      </div>
      <BoardSidebar />
    </main>
  );
}
