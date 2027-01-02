import { Link, useParams, useSearchParams } from "react-router-dom";
import { ApiError, catalogApi, type FeedItem, type Neighborhood, publicationApi } from "./api/client";
import BoardPage, { BoardHeading, ListState } from "./components/BoardPage";
import CursorPagination from "./components/CursorPagination";
import PageState from "./components/PageState";
import { PostRows } from "./components/PostRows";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { useCursorPagination } from "./hooks/useCursorPagination";

/** Everything posted about one neighborhood in a single list, newest first. */
export default function TownLandingPage() {
  const { townSlug = "" } = useParams();
  const [params, setParams] = useSearchParams();
  const page = Math.max(1, Number(params.get("page") ?? "1") || 1);
  const { data: town, error: requestError } = useAbortableRequest<Neighborhood>((signal) => catalogApi.neighborhood(townSlug, signal), [townSlug]);
  const feed = useCursorPagination<FeedItem>({
    enabled: Boolean(town),
    page,
    pageSize: 20,
    queryKey: `town|${town?.id ?? ""}`,
    fetchPage: (cursor, signal) => publicationApi.town(town?.id ?? "", cursor, signal),
  });
  const error = requestError instanceof ApiError && requestError.status === 404 ? "지역을 찾을 수 없습니다." : requestError ? "지역 정보를 불러오지 못했습니다." : null;
  if (error) return <PageState message={error}><Link className="button button-soft" to="/campaigns/neighborhood-map">동네 목록</Link></PageState>;
  if (!town) return <PageState loading message="지역 정보를 불러오는 중..." />;
  return (
    <BoardPage>
      <BoardHeading title={town.name}><Link className="button button-soft" to="/campaigns/neighborhood-map">다른 동네</Link></BoardHeading>
      <section className="ruled-list" aria-busy={feed.loading}>
        <ListState loading={feed.loading} loadingText="이 동네 글을 불러오는 중..." error={feed.error} empty={feed.items.length ? null : "아직 이 동네에 올라온 글이 없습니다."}>
          <PostRows items={feed.items} label={`${town.name} 글 목록`} />
          <CursorPagination page={page} hasPrevious={page > 1} hasNext={feed.hasNext} disabled={feed.loading} onPageChange={(next) => setParams(next <= 1 ? {} : { page: String(next) })} />
        </ListState>
      </section>
    </BoardPage>
  );
}
