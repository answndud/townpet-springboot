import { Link, useParams } from "react-router-dom";
import { ApiError, apiFetch, catalogApi, normalizeFeedPage, type Breed, type FeedItem, type FeedPage } from "./api/client";
import BoardPage, { BoardHeading, ListState } from "./components/BoardPage";
import PageState from "./components/PageState";
import { PostRows } from "./components/PostRows";
import WriteLink from "./components/WriteLink";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { useLoadMore } from "./hooks/useLoadMore";

export default function BreedLoungePage() {
  const { breedCode = "" } = useParams();
  const { data: breed, error: breedError } = useAbortableRequest<Breed>((signal) => catalogApi.breed(breedCode, signal), [breedCode]);
  const { items, error: feedError, loading, retry, more } = useLoadMore<FeedItem>(async (cursor, signal) => {
    const page = normalizeFeedPage(await apiFetch<FeedPage>(`/api/lounges/breeds/${encodeURIComponent(breedCode)}/posts${cursor ? `?cursor=${encodeURIComponent(cursor)}` : ""}`, { signal }));
    return { items: page.items, nextCursor: page.page.hasNext ? page.page.nextCursor : null };
  }, [breedCode]);
  if (breedError) return <PageState message={breedError instanceof ApiError && breedError.status === 404 ? "품종 게시판을 찾을 수 없습니다." : "품종 정보를 불러오지 못했습니다."}><Link className="button button-soft" to="/">전체 글</Link></PageState>;
  if (!breed) return <PageState loading message="품종 정보를 불러오는 중..." />;
  const writePath = `/posts/new?animal=${breed.species.toLowerCase()}&breed=${encodeURIComponent(breed.name)}`;
  return (
    <BoardPage>
      <BoardHeading title={`${breed.name} 게시판`} note={`${breed.description ? `${breed.description} ` : ""}제목이나 내용에 "${breed.name}"라는 말이 있는 글이 모입니다.`}>
        <WriteLink to={writePath} guestTo={`/guest${writePath}`}>글쓰기</WriteLink>
      </BoardHeading>
      <section className="ruled-list">
        <ListState loading={loading} error={feedError ? "글을 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "아직 이 품종이 나온 글이 없습니다."}>
          <PostRows items={items} label={`${breed.name} 게시글`} />
        </ListState>
        {more}
      </section>
    </BoardPage>
  );
}
