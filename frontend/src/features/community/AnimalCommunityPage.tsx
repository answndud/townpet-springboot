import { useState } from "react";
import { Link, Navigate, useLocation, useParams, useSearchParams } from "react-router-dom";
import { apiFetch, commonBoardApi, communityApi, type Breed, type FeedItem } from "../../api/client";
import BoardPage, { BoardHeading, ListState } from "../../components/BoardPage";
import BoardSearch, { searchFieldOf } from "../../components/BoardSearch";
import CursorPagination from "../../components/CursorPagination";
import PageState from "../../components/PageState";
import { PostRows } from "../../components/PostRows";
import WriteLink from "../../components/WriteLink";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { useCursorPagination } from "../../hooks/useCursorPagination";
import { ANIMAL_BOARD_GROUPS } from "../member/AnimalBoardCatalog";
import { TYPE_LEAD, animalBoardPath, animalLabel, siblingBoards } from "./boards";

const ANIMAL_BOARD_TABS = [
  ["all", "전체"],
  ["free", "자유"],
  ["questions", "질문"],
  ["showcase", "자랑"],
  ["product-reviews", "리뷰"],
] as const;

const COMMON_BOARDS = [
  ["all", "전체"],
  ["adoption", "입양"],
  ["lost-found", "찾습니다"],
  ["hospital-reviews", "병원 리뷰"],
  ["gatherings", "모임"],
  ["marketplace", "거래"],
  ["care", "돌봄"],
  ["volunteer", "봉사"],
] as const;

/** Boards that also have a page of their own with more ways to search. */
const DOMAIN_BOARDS = new Set(["lost-found", "gatherings", "care", "hospital-reviews", "volunteer"]);

const ANIMAL_CODES = new Set<string>(ANIMAL_BOARD_GROUPS.flatMap((group) => group.options.map((option) => option.code)));

function normalizeAnimalCode(raw: string) {
  const code = raw.toUpperCase();
  return code === "ALL" || ANIMAL_CODES.has(code) ? code : null;
}

function writePath(mode: "animal" | "common", animalCode: string, board: string): string {
  if (mode === "animal") {
    const params = new URLSearchParams();
    if (animalCode !== "ALL") params.set("animal", animalCode.toLowerCase());
    if (board !== "all" && board !== "free") params.set("board", board === "product-reviews" ? "reviews" : board);
    const query = params.toString();
    return `/posts/new${query ? `?${query}` : ""}`;
  }
  const paths: Record<string, string> = {
    all: "/posts/new",
    adoption: "/adoptions/new",
    "lost-found": "/lost-found/new",
    "hospital-reviews": "/hospital-reviews/new",
    gatherings: "/gatherings/new",
    marketplace: "/marketplace/new",
    care: "/care/new",
    volunteer: "/volunteer/new",
  };
  return paths[board] ?? "/posts/new";
}

export function CommonBoardPage() {
  const { boardCode } = useParams();
  const location = useLocation();
  if (boardCode === "marketplace") return <Navigate to={`/marketplace${location.search}`} replace />;
  return <CommunityBoardPage mode="common" />;
}

export default function AnimalCommunityPage() {
  return <CommunityBoardPage mode="animal" />;
}

function CommunityBoardPage({ mode }: { mode: "animal" | "common" }) {
  const { animalCode: rawAnimalCode = "all", boardCode: rawBoardCode = "all" } = useParams();
  const animalCode = mode === "animal" ? normalizeAnimalCode(rawAnimalCode) : "ALL";
  const boardTabs = mode === "animal" ? ANIMAL_BOARD_TABS : COMMON_BOARDS;
  const boardCode = boardTabs.some(([code]) => code === rawBoardCode) ? rawBoardCode : null;
  const [searchParams, setSearchParams] = useSearchParams();
  const query = searchParams.get("q") ?? "";
  const searchField = searchFieldOf(searchParams.get("searchField"));
  const popularView = mode === "animal" && searchParams.get("view") === "popular";
  const [retryVersion, setRetryVersion] = useState(0);
  const page = Math.max(1, Number(searchParams.get("page") ?? "1") || 1);
  const queryKey = `${mode}|${animalCode}|${boardCode}|${query}|${searchField}|${popularView ? "popular" : "latest"}|${retryVersion}`;
  const feed = useCursorPagination<FeedItem>({
    enabled: Boolean(boardCode && (mode === "common" || animalCode)),
    page,
    pageSize: 20,
    queryKey,
    fetchPage: (cursor, signal) => mode === "common"
      ? commonBoardApi.feed(boardCode ?? "all", { query, searchField, cursor, signal })
      : communityApi.feed((animalCode ?? "ALL").toLowerCase(), boardCode ?? "all", { query, searchField, cursor, signal, sort: popularView ? "POPULAR" : "LATEST" }),
  });

  const hasBreeds = mode === "animal" && (animalCode === "DOG" || animalCode === "CAT");
  const { data: breeds } = useAbortableRequest<Breed[]>((signal) => hasBreeds ? apiFetch("/api/v1/catalog/breeds", { signal }) : Promise.resolve([]), [hasBreeds]);
  const ownBreeds = Array.isArray(breeds) ? breeds.filter((breed) => breed.species === animalCode) : [];

  if (!animalCode || !boardCode) {
    return <PageState title="페이지를 찾을 수 없습니다" message="없는 게시판 주소입니다."><Link className="button button-soft" to={mode === "common" ? "/boards/all" : "/animals/all"}>게시판 목록</Link></PageState>;
  }

  const animalPath = animalBoardPath(animalCode);
  const tabLabel = boardTabs.find(([code]) => code === boardCode)?.[1] ?? "전체";
  const title = mode === "animal"
    ? animalCode === "ALL" ? "전체 동물 게시판" : `${animalLabel(animalCode)} 게시판`
    : boardCode === "all" ? "공통 게시판" : `${tabLabel} 게시판`;
  const writeTo = writePath(mode, animalCode, boardCode);
  const siblings = mode === "animal" ? siblingBoards(animalCode) : [];
  const tabHref = (code: string) => `${animalPath}${code === "all" ? "" : `/${code}`}${popularView ? "?view=popular" : ""}`;

  function change(changes: Record<string, string>) {
    const next = new URLSearchParams(searchParams);
    next.delete("page");
    for (const [key, value] of Object.entries(changes)) {
      if (value) next.set(key, value); else next.delete(key);
    }
    setSearchParams(next);
  }

  return (
    <BoardPage>
      <BoardHeading title={title}>
        <WriteLink to={writeTo} guestTo={writeTo.startsWith("/posts/new") ? `/guest${writeTo}` : undefined}>글쓰기</WriteLink>
      </BoardHeading>
      {siblings.length > 1 ? (
        <nav className="sibling-boards" aria-label="비슷한 동물 게시판">
          {siblings.map((code) => <Link key={code} to={animalBoardPath(code)} aria-current={code === animalCode ? "page" : undefined}>{animalLabel(code)}</Link>)}
        </nav>
      ) : null}
      {ownBreeds.length ? (
        <nav className="sibling-boards" aria-label="품종 게시판">
          <span>품종</span>
          {ownBreeds.map((breed) => <Link key={breed.code} to={`/lounges/breeds/${breed.code}`}>{breed.name}</Link>)}
        </nav>
      ) : null}
      <section className={mode === "common" && !DOMAIN_BOARDS.has(boardCode) ? "ruled-list" : undefined} aria-busy={feed.loading}>
        {mode === "animal" ? (
          <div className="list-toolbar">
            <nav aria-label={`${title} 메뉴`}>
              {boardTabs.map(([code, label]) => <Link key={code} to={tabHref(code)} aria-current={code === boardCode ? "page" : undefined}>{label}</Link>)}
            </nav>
            <button className="toolbar-end" type="button" aria-pressed={popularView} onClick={() => change({ view: popularView ? "" : "popular" })}>인기글</button>
          </div>
        ) : DOMAIN_BOARDS.has(boardCode) ? <div className="list-toolbar"><Link className="toolbar-end" to={`/${boardCode}`}>자세히 찾기</Link></div> : null}
        <ListState loading={feed.loading} loadingText="게시글을 불러오는 중..." error={feed.error} onRetry={() => setRetryVersion((current) => current + 1)}
          empty={feed.items.length ? null : query ? "검색 결과가 없습니다. 다른 단어로 찾아보세요." : popularView ? "아직 인기글이 없습니다." : "아직 글이 없습니다. 첫 글을 남겨보세요."}>
          <PostRows items={feed.items} label={`${title} ${tabLabel} 게시글 목록`} lead={mode === "animal" && animalCode !== "ALL" ? TYPE_LEAD : mode === "common" && boardCode !== "all" ? null : undefined} />
          <CursorPagination page={page} hasPrevious={page > 1} hasNext={feed.hasNext} disabled={feed.loading} onPageChange={(next) => {
            const params = new URLSearchParams(searchParams);
            if (next <= 1) params.delete("page"); else params.set("page", String(next));
            setSearchParams(params);
          }} />
        </ListState>
        <BoardSearch label="게시판 검색" inputLabel={mode === "common" ? "공통 게시판에서 검색" : "이 동물 게시판에서 검색"} query={query} field={searchField}
          onSearch={(q, field) => change({ q, searchField: field === "ALL" ? "" : field })} />
      </section>
    </BoardPage>
  );
}
