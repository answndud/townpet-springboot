import { useSearchParams } from "react-router-dom";
import { publicationApi, type FeedItem } from "./api/client";
import BoardPage, { BoardHeading, ListState } from "./components/BoardPage";
import CursorPagination from "./components/CursorPagination";
import MyPostsNav from "./components/MyPostsNav";
import { PostRows } from "./components/PostRows";
import { useCursorPagination } from "./hooks/useCursorPagination";

export default function FollowingPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const page = Math.max(1, Number(searchParams.get("page") ?? "1") || 1);
  const feed = useCursorPagination<FeedItem>({ page, pageSize: 20, queryKey: "following", fetchPage: (cursor, signal) => publicationApi.following(cursor, signal) });
  return (
    <BoardPage>
      <BoardHeading title="팔로우한 회원 글" />
      <section aria-label="팔로우한 회원 글 목록" aria-busy={feed.loading}>
        <MyPostsNav current="/following" />
        <ListState loading={feed.loading} loadingText="글을 불러오는 중..." error={feed.error ? "글을 불러오지 못했습니다." : null} empty={feed.items.length ? null : "아직 글이 없습니다. 회원 프로필에서 팔로우하면 그 회원의 새 글이 여기에 모입니다."}>
          <PostRows items={feed.items} label="팔로우한 회원 글" />
          <CursorPagination page={page} hasPrevious={page > 1} hasNext={feed.hasNext} disabled={feed.loading} onPageChange={(next) => setSearchParams(next <= 1 ? {} : { page: String(next) })} />
        </ListState>
      </section>
    </BoardPage>
  );
}
