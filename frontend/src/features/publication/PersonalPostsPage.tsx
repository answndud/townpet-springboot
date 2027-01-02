import { useEffect, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { ApiError, apiMutate, memberApi, type Publication } from "../../api/client";
import BoardPage, { BoardHeading, DataRows, ListState } from "../../components/BoardPage";
import BoardSearch, { searchFieldOf } from "../../components/BoardSearch";
import MyPostsNav from "../../components/MyPostsNav";
import { useLoadMore } from "../../hooks/useLoadMore";
import { formatListTime } from "../../utils/date";
import { boardLabel, publicationAnimal } from "../community/boards";

export default function PersonalPostsPage({ saved = false }: { saved?: boolean }) {
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const query = searchParams.get("q") ?? "";
  const deleted = !saved && searchParams.get("deleted") === "true";
  const searchField = searchFieldOf(searchParams.get("searchField"));
  const { items, error: requestError, loading, retry, more } = useLoadMore<Publication>((cursor, signal) => {
    const input = { query, searchField: query && searchField !== "ALL" ? searchField : "", cursor };
    return saved ? memberApi.savedPosts(input, signal) : memberApi.myPosts({ ...input, deleted }, signal);
  }, [saved, deleted, query, searchField]);
  const [restored, setRestored] = useState<string[]>([]);
  const [restoring, setRestoring] = useState<string | null>(null);
  const [restoreError, setRestoreError] = useState<string | null>(null);
  useEffect(() => { setRestored([]); setRestoreError(null); }, [deleted]);
  async function restore(item: Publication) {
    if (restoring) return;
    setRestoring(item.id); setRestoreError(null);
    try {
      await apiMutate(`/api/v1/publications/${item.id}/restore`, { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ version: item.version }) });
      setRestored((current) => [...current, item.id]);
    } catch (failure) {
      setRestoreError(failure instanceof ApiError && failure.status === 409 ? "운영자가 내린 글이라 되돌릴 수 없습니다." : "글을 되돌리지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally { setRestoring(null); }
  }
  const error = requestError instanceof ApiError && requestError.status === 401 ? "로그인이 필요합니다." : requestError ? "게시글을 불러오지 못했습니다." : null;
  useEffect(() => {
    if (requestError instanceof ApiError && requestError.status === 401) navigate(`/login?next=${saved ? "/saved" : "/my-posts"}`, { replace: true });
  }, [navigate, requestError, saved]);
  return (
    <BoardPage>
      <BoardHeading title={saved ? "저장한 글" : deleted ? "지운 글" : "내가 쓴 글"} note={deleted ? "되돌리면 댓글과 사진까지 다시 보입니다. 지운 지 90일이 지나면 완전히 삭제됩니다." : undefined}>{saved || deleted ? null : <Link className="button button-primary" to="/posts/new">글쓰기</Link>}</BoardHeading>
      <section aria-label={saved ? "저장한 게시글 목록" : "내 게시글 목록"} aria-busy={loading}>
        <MyPostsNav current={saved ? "/saved" : deleted ? "/my-posts?deleted=true" : "/my-posts"} />
        {restoreError ? <p className="form-error" role="alert">{restoreError}</p> : null}
        <ListState loading={loading} loadingText="게시글을 불러오는 중..." error={error} onRetry={retry}
          empty={items.length ? null : query ? "검색 결과가 없습니다. 다른 단어로 찾아보세요." : saved ? "저장한 글이 없습니다. 글 아래의 저장 버튼을 누르면 여기에 모입니다." : deleted ? "지운 글이 없습니다." : "아직 쓴 글이 없습니다."}>
          <DataRows label={saved ? "저장한 글" : deleted ? "지운 글" : "내가 쓴 글"} lead={{ label: "게시판", width: "84px" }}
            columns={[...(saved ? [{ label: "글쓴이", width: "96px" }] : []), { label: "시간", width: "64px", number: true }, ...(deleted ? [{ label: "되돌리기", width: "88px" }] : [])]}
            rows={items.map((item) => {
              const time = <time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time>;
              if (deleted) {
                const back = restored.includes(item.id);
                return { key: item.id, href: back ? `/posts/${item.id}` : undefined, lead: boardLabel({ ...item, animalInterestCode: publicationAnimal(item) }), title: item.title, cells: [time, back ? "되돌림" : <button className="button button-soft" type="button" aria-label={`${item.title} 되돌리기`} disabled={Boolean(restoring)} onClick={() => void restore(item)}>되돌리기</button>] };
              }
              return { key: item.id, href: `/posts/${item.id}`, lead: boardLabel({ ...item, animalInterestCode: publicationAnimal(item) }), title: item.title, cells: saved ? [item.authorNickname ?? (item.authorId ? "회원" : "비회원"), time] : [time] };
            })} />
        </ListState>
        {more}
        <BoardSearch label="게시글 검색" inputLabel="검색어" query={query} field={searchField}
          onSearch={(q, field) => setSearchParams({ ...(deleted ? { deleted: "true" } : {}), ...(q ? { q } : {}), ...(field !== "ALL" ? { searchField: field } : {}) })} />
      </section>
    </BoardPage>
  );
}
