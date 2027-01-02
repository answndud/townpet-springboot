import { Link, useSearchParams } from "react-router-dom";
import { lostFoundApi, publicationApi, type FeedItem, type LostFoundAlert, type PopularFeedItem, type PopularFeedPage } from "./api/client";
import BoardSidebar from "./components/BoardSidebar";
import CursorPagination from "./components/CursorPagination";
import { PopularRows, PostRows, SectionHeading } from "./components/PostRows";
import LostFoundRows, { AlertState } from "./features/lostfound/LostFoundRows";
import { isReview, REVIEW_TYPES } from "./features/community/boards";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { useCursorPagination } from "./hooks/useCursorPagination";

const TYPE_TABS = [
  ["", "전체"],
  ["FREE_BOARD", "자유"],
  ["QA_QUESTION", "질문"],
  ["PET_SHOWCASE", "자랑"],
  [REVIEW_TYPES, "리뷰"],
] as const;

// Gatherings, care and the like have menus and side lists of their own, so the newest posts leave them out.
const POST_TYPES = TYPE_TABS.map(([code]) => code).filter(Boolean).join();

const SEARCH_FIELD_TABS = [
  ["ALL", "제목+내용"],
  ["TITLE", "제목"],
  ["BODY", "내용"],
] as const;

type SearchField = (typeof SEARCH_FIELD_TABS)[number][0];

/** What the front page shows above the newest posts. */
function HomeHighlights({ alerts }: { alerts: LostFoundAlert[] }) {
  const popular = useAbortableRequest<PopularFeedPage>((signal) => publicationApi.popular({ limit: 10, fill: true, signal }), []);
  const popularItems = popular.data?.items ?? [];
  return (
    <>
      {popular.loading || popular.error || popularItems.length ? (
        <section className="home-popular" aria-busy={popular.loading}>
          <SectionHeading title="인기글" href="/?view=popular" />
          {popular.error ? <p className="list-state" role="alert">인기글을 불러오지 못했습니다.</p> : <PopularRows items={popularItems} />}
        </section>
      ) : null}
      {alerts.length ? (
        <section className="home-lost-narrow">
          <SectionHeading title="찾습니다" href="/lost-found" />
          <LostFoundRows alerts={alerts.slice(0, 1)} />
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
  const askedType = searchParams.get("type") ?? "";
  const type = query ? "" : TYPE_TABS.find(([code]) => code === (askedType === "REVIEW" || isReview(askedType) ? REVIEW_TYPES : askedType))?.[0] ?? "";
  const page = Math.max(1, Number(searchParams.get("page") ?? "1") || 1);
  // The list of newest posts by itself; the front page shows only its first page, below the highlights.
  const latestView = !popularView && !query && (searchParams.get("view") === "latest" || page > 1);
  const latest = useCursorPagination<FeedItem>({
    enabled: !popularView,
    page,
    pageSize: 20,
    queryKey: `latest|${query}|${searchField}|${type}`,
    fetchPage: (cursor, signal) => publicationApi.feed({ cursor, query, searchField, type: type || (query ? undefined : POST_TYPES), signal }),
  });
  const popular = useCursorPagination<PopularFeedItem>({
    enabled: popularView,
    page,
    pageSize: 20,
    queryKey: "popular",
    fetchPage: (cursor, signal) => publicationApi.popular({ cursor, fill: true, signal }),
  });
  const feed = popularView ? popular : latest;

  function change(changes: Record<string, string>) {
    const next = new URLSearchParams(searchParams);
    next.delete("page");
    if (latestView) next.set("view", "latest");
    for (const [key, value] of Object.entries(changes)) {
      if (value) next.set(key, value); else next.delete(key);
    }
    setSearchParams(next);
  }

  const title = query ? `‘${query}’ 검색 결과` : popularView ? "인기글" : latestView ? "최신글" : "메인";
  const showHighlights = !popularView && !latestView && !query;
  const lost = useAbortableRequest((signal) => showHighlights ? lostFoundApi.list({ limit: 3 }, signal) : Promise.resolve(null), [showHighlights]);
  const alerts = (showHighlights && lost.data?.items) || [];
  return (
    <main className="page board-layout home-page">
      <div className="board-main">
        <h1 className={query || popularView || latestView ? undefined : "visually-hidden"}>{title}</h1>
        {showHighlights ? <HomeHighlights alerts={alerts} /> : null}
        <section className={popularView ? "ruled-list" : undefined} aria-busy={feed.loading}>
          {popularView ? null : (
            <div className="list-toolbar">
              {showHighlights ? <h2>최신글</h2> : null}
              <div role="group" aria-label={query ? "검색 위치" : "글 종류"}>
                {query
                  ? SEARCH_FIELD_TABS.map(([field, label]) => <button key={field} type="button" aria-pressed={field === searchField} onClick={() => change({ searchField: field === "ALL" ? "" : field })}>{label}</button>)
                  : TYPE_TABS.map(([code, label]) => <button key={label} type="button" aria-pressed={code === type} onClick={() => change({ type: code === REVIEW_TYPES ? "REVIEW" : code })}>{label}</button>)}
              </div>
              {showHighlights ? <Link className="list-toolbar-more" to={`/?view=latest${type ? `&type=${type === REVIEW_TYPES ? "REVIEW" : type}` : ""}`}>더보기</Link> : null}
            </div>
          )}
          {feed.error ? <p className="list-state" role="alert">글을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.</p>
            : feed.loading ? <p className="list-state" role="status">글을 불러오는 중...</p>
              : !feed.items.length ? <p className="list-state">{query ? "검색 결과가 없습니다. 다른 단어로 찾아보세요." : "아직 글이 없습니다. 첫 글을 남겨보세요."}</p>
                : popularView ? <PopularRows items={popular.items} withDetails /> : <PostRows items={latest.items} label={query ? "검색 결과" : "최신글 목록"} />}
          {!feed.loading && !feed.error && feed.items.length ? <CursorPagination page={page} hasPrevious={page > 1} hasNext={feed.hasNext} disabled={feed.loading} onPageChange={(next) => {
            const params = new URLSearchParams(searchParams);
            if (showHighlights) params.set("view", "latest");
            if (next <= 1) params.delete("page"); else params.set("page", String(next));
            setSearchParams(params);
          }} /> : null}
        </section>
      </div>
      <BoardSidebar lead={alerts.length ? (
        <section className="home-lost-wide">
          <SectionHeading title="찾습니다" href="/lost-found" />
          <ul>{alerts.map((alert) => <li key={alert.id}><Link to={`/lost-found/${alert.id}`}><span>{alert.title}</span><AlertState alert={alert} /></Link></li>)}</ul>
        </section>
      ) : null} />
    </main>
  );
}
