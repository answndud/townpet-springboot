import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { ApiError, apiFetch, catalogApi, normalizeFeedPage, type Breed, type FeedPage } from "./api/client";
import BoardPage, { BoardHeading, ListState } from "./components/BoardPage";
import PageState from "./components/PageState";
import { PostRows } from "./components/PostRows";
import WriteLink from "./components/WriteLink";

export default function BreedLoungePage() {
  const { breedCode = "" } = useParams();
  const [breed, setBreed] = useState<Breed | null>(null);
  const [feed, setFeed] = useState<FeedPage | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    const controller = new AbortController();
    Promise.all([
      catalogApi.breed(breedCode, controller.signal),
      apiFetch<FeedPage>(`/api/lounges/breeds/${encodeURIComponent(breedCode)}/posts`, { signal: controller.signal }).then(normalizeFeedPage),
    ]).then(([loadedBreed, loadedFeed]) => { setBreed(loadedBreed); setFeed(loadedFeed); }).catch((requestError: unknown) => {
      if (requestError instanceof DOMException && requestError.name === "AbortError") return;
      if (controller.signal.aborted) return;
      setError(requestError instanceof ApiError && requestError.status === 404 ? "품종 게시판을 찾을 수 없습니다." : "품종 정보를 불러오지 못했습니다.");
    });
    return () => controller.abort();
  }, [breedCode]);
  if (error) return <PageState message={error}><Link className="button button-soft" to="/">전체 글</Link></PageState>;
  if (!breed || !feed) return <PageState loading message="품종 정보를 불러오는 중..." />;
  const writePath = `/posts/new?animal=${breed.species.toLowerCase()}`;
  return (
    <BoardPage>
      <BoardHeading title={`${breed.name} 게시판`} note={breed.description}>
        <WriteLink to={writePath} guestTo={`/guest${writePath}`}>글쓰기</WriteLink>
      </BoardHeading>
      <section className="ruled-list">
        <ListState loading={false} empty={feed.items.length ? null : "아직 이 품종이 나온 글이 없습니다."}>
          <PostRows items={feed.items} label={`${breed.name} 게시글`} />
        </ListState>
      </section>
    </BoardPage>
  );
}
