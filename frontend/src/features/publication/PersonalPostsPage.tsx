import { useEffect, useMemo, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { ApiError, memberApi, type Publication } from "../../api/client";
import BoardPage, { BoardHeading, DataRows, ListState } from "../../components/BoardPage";
import BoardSearch, { searchFieldOf } from "../../components/BoardSearch";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { formatListTime } from "../../utils/date";
import { boardLabel, publicationAnimal } from "../community/boards";

export default function PersonalPostsPage({ saved = false }: { saved?: boolean }) {
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const query = searchParams.get("q") ?? "";
  const searchField = searchFieldOf(searchParams.get("searchField"));
  const { data: firstPage, error: requestError, loading } = useAbortableRequest<{ items: Publication[]; nextCursor: string | null }>((signal) => saved ? memberApi.savedPosts(signal).then((items) => ({ items, nextCursor: null })) : memberApi.myPosts(signal), [saved]);
  const [moreItems, setMoreItems] = useState<Publication[]>([]);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [loadingMore, setLoadingMore] = useState(false);
  const [moreError, setMoreError] = useState(false);
  useEffect(() => {
    setMoreItems([]);
    setMoreError(false);
    setNextCursor(firstPage?.nextCursor ?? null);
  }, [firstPage]);
  const items = useMemo(() => [...(firstPage?.items ?? []), ...moreItems], [firstPage, moreItems]);
  async function loadMore() {
    if (!nextCursor || loadingMore) return;
    setLoadingMore(true);
    setMoreError(false);
    try {
      const page = await memberApi.myPosts(undefined, nextCursor);
      setMoreItems((current) => {
        const known = new Set([...items, ...current].map((item) => item.id));
        return [...current, ...page.items.filter((item) => !known.has(item.id))];
      });
      setNextCursor(page.nextCursor);
    } catch {
      setMoreError(true);
    } finally {
      setLoadingMore(false);
    }
  }
  const error = requestError instanceof ApiError && requestError.status === 401 ? "로그인이 필요합니다." : requestError ? "게시글을 불러오지 못했습니다." : null;
  useEffect(() => {
    if (requestError instanceof ApiError && requestError.status === 401) navigate(`/login?next=${saved ? "/saved" : "/my-posts"}`, { replace: true });
  }, [navigate, requestError, saved]);
  const filteredItems = useMemo(() => {
    const normalizedQuery = query.trim().toLocaleLowerCase();
    if (!normalizedQuery) return items;
    return items.filter((item) => {
      const value = searchField === "TITLE" ? item.title : searchField === "BODY" ? item.body : `${item.title} ${item.body}`;
      return value.toLocaleLowerCase().includes(normalizedQuery);
    });
  }, [items, query, searchField]);
  return (
    <BoardPage>
      <BoardHeading title={saved ? "저장한 글" : "내가 쓴 글"}><Link className="button button-primary" to="/posts/new">글쓰기</Link></BoardHeading>
      <section aria-label={saved ? "저장한 게시글 목록" : "내 게시글 목록"} aria-busy={loading}>
        <div className="list-toolbar">
          <nav aria-label="내 글 메뉴">
            <Link to="/my-posts" aria-current={saved ? undefined : "page"}>내가 쓴 글</Link>
            <Link to="/saved" aria-current={saved ? "page" : undefined}>저장한 글</Link>
          </nav>
        </div>
        <ListState loading={loading} loadingText="게시글을 불러오는 중..." error={error}
          empty={filteredItems.length ? null : query ? "검색 결과가 없습니다. 다른 단어로 찾아보세요." : saved ? "저장한 글이 없습니다. 글 아래의 저장 버튼을 누르면 여기에 모입니다." : "아직 쓴 글이 없습니다."}>
          <DataRows label={saved ? "저장한 글" : "내가 쓴 글"} lead={{ label: "게시판", width: "84px" }}
            columns={[...(saved ? [{ label: "글쓴이", width: "96px" }] : []), { label: "시간", width: "64px", number: true }]}
            rows={filteredItems.map((item) => {
              const time = <time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time>;
              return { key: item.id, href: `/posts/${item.id}`, lead: boardLabel({ ...item, animalInterestCode: publicationAnimal(item) }), title: item.title, cells: saved ? [item.authorNickname ?? (item.authorId ? "회원" : "비회원"), time] : [time] };
            })} />
        </ListState>
        {moreError ? <p className="list-state" role="alert">게시글을 더 불러오지 못했습니다.</p> : null}
        {!loading && nextCursor ? <p className="list-more"><button className="button button-soft" type="button" disabled={loadingMore} onClick={() => void loadMore()}>{loadingMore ? "불러오는 중..." : "더 보기"}</button></p> : null}
        <BoardSearch label="게시글 검색" inputLabel="검색어" query={query} field={searchField}
          onSearch={(q, field) => setSearchParams({ ...(q ? { q } : {}), ...(field !== "ALL" ? { searchField: field } : {}) })} />
      </section>
    </BoardPage>
  );
}
