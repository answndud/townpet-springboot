import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { publicationApi, type FeedItem } from "../../api/client";
import BoardPage, { BoardHeading, ListState } from "../../components/BoardPage";
import BoardSearch, { searchFieldOf } from "../../components/BoardSearch";
import CursorPagination from "../../components/CursorPagination";
import { PostRows } from "../../components/PostRows";
import WriteLink from "../../components/WriteLink";
import { useCursorPagination } from "../../hooks/useCursorPagination";
import { REVIEW_KINDS, REVIEW_TYPES, TYPE_LEAD } from "./boards";
import ReviewTabs from "./ReviewTabs";

/** Reviews of every kind, or of the one the address names. */
export default function ReviewsPage() {
  const [params, setParams] = useSearchParams();
  const kind = REVIEW_KINDS.find(({ code }) => code === params.get("kind") && code !== "hospital");
  const query = params.get("q") ?? "";
  const searchField = searchFieldOf(params.get("searchField"));
  const page = Math.max(1, Number(params.get("page") ?? "1") || 1);
  const [retryVersion, setRetryVersion] = useState(0);
  const feed = useCursorPagination<FeedItem>({
    enabled: true,
    page,
    pageSize: 20,
    queryKey: `reviews|${kind?.code ?? ""}|${query}|${searchField}|${retryVersion}`,
    fetchPage: (cursor, signal) => publicationApi.feed({ cursor, query, searchField, type: kind?.type ?? REVIEW_TYPES, signal }),
  });
  const title = kind ? `${kind.label} 리뷰` : "리뷰";
  const writeTo = `/posts/new?board=${kind ? `${kind.code}-reviews` : "reviews"}`;

  function change(changes: Record<string, string>) {
    const next = new URLSearchParams(params);
    next.delete("page");
    for (const [key, value] of Object.entries(changes)) {
      if (value) next.set(key, value); else next.delete(key);
    }
    setParams(next);
  }

  return (
    <BoardPage>
      <BoardHeading title={title}><WriteLink to={writeTo} guestTo={`/guest${writeTo}`}>리뷰 쓰기</WriteLink></BoardHeading>
      <section aria-busy={feed.loading}>
        <ReviewTabs current={kind?.type ?? null} />
        <ListState loading={feed.loading} loadingText="리뷰를 불러오는 중..." error={feed.error} onRetry={() => setRetryVersion((current) => current + 1)}
          empty={feed.items.length ? null : query ? "검색 결과가 없습니다. 다른 단어로 찾아보세요." : "아직 리뷰가 없습니다. 첫 리뷰를 남겨보세요."}>
          <PostRows items={feed.items} label={`${title} 목록`} lead={kind ? null : TYPE_LEAD} />
          <CursorPagination page={page} hasPrevious={page > 1} hasNext={feed.hasNext} disabled={feed.loading} onPageChange={(next) => change({ page: next <= 1 ? "" : String(next) })} />
        </ListState>
        <BoardSearch label="리뷰 검색" inputLabel="리뷰에서 검색" query={query} field={searchField} onSearch={(q, field) => change({ q, searchField: field === "ALL" ? "" : field })} />
      </section>
    </BoardPage>
  );
}
