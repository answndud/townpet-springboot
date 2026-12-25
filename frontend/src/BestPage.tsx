import { useSearchParams } from "react-router-dom";
import { publicationApi, type PopularFeedItem } from "./api/client";
import BoardPage, { BoardHeading, ListState } from "./components/BoardPage";
import CursorPagination from "./components/CursorPagination";
import { PopularRows } from "./components/PostRows";
import { useCursorPagination } from "./hooks/useCursorPagination";

export default function BestPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const page = Math.max(1, Number(searchParams.get("page") ?? "1") || 1);
  const feed = useCursorPagination<PopularFeedItem>({
    page,
    pageSize: 20,
    queryKey: "best",
    fetchPage: (cursor, signal) => publicationApi.popular({ cursor, signal }),
  });
  return (
    <BoardPage>
      <BoardHeading title="인기글" />
      <section className="ruled-list" aria-busy={feed.loading}>
        <ListState loading={feed.loading} loadingText="인기글을 불러오는 중..." error={feed.error ? "인기글을 불러오지 못했습니다." : null} empty={feed.items.length ? null : "아직 인기글이 없습니다."}>
          <PopularRows items={feed.items} withDetails />
          <CursorPagination page={page} hasPrevious={page > 1} hasNext={feed.hasNext} disabled={feed.loading} onPageChange={(next) => {
            const params = new URLSearchParams(searchParams);
            if (next <= 1) params.delete("page"); else params.set("page", String(next));
            setSearchParams(params);
          }} />
        </ListState>
      </section>
    </BoardPage>
  );
}
