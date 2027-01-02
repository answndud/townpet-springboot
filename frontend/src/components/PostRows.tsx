import { type ReactNode } from "react";
import { Link } from "react-router-dom";
import type { FeedItem, PopularFeedItem } from "../api/client";
import { boardLabel } from "../features/community/boards";
import { formatListTime } from "../utils/date";

export function SectionHeading({ id, title, href, more }: { id?: string; title: ReactNode; href?: string; more?: string }) {
  return (
    <div className="section-heading">
      <h2 id={id}>{title}</h2>
      {href ? <Link to={href}>{more ?? "더보기"}</Link> : null}
    </div>
  );
}

/** The first photo of a post. The title beside it already says what the row is. */
export function RowPhoto({ src }: { src?: string | null }) {
  return src ? <img className="row-photo" src={src} alt="" width={36} height={36} loading="lazy" /> : null;
}

export function CommentCount({ count }: { count?: number | null }) {
  return count ? <span className="comment-count" aria-label={`댓글 ${count}개`}>{count}</span> : null;
}

function authorLabel(item: FeedItem) {
  if (item.authorId) return item.authorNickname ?? "회원";
  return item.kind === "PUBLICATION" ? "비회원" : "운영팀";
}

const WELL_LIKED = 20;

function Count({ name, value }: { name: string; value?: number | null }) {
  return value == null ? <span className="no-count" aria-hidden="true">-</span> : <><span className="row-label">{name} </span>{value.toLocaleString("ko-KR")}</>;
}

/** Without a `lead` each row names its board; `null` leaves that out where every row is from the same one. */
export function PostRows({ items, currentId, label, lead }: { items: FeedItem[]; currentId?: string; label: string; lead?: { label: string; text: (item: FeedItem) => string } | null }) {
  // Some boards, such as adoption, count neither views nor likes.
  const counted = items.some((item) => item.viewCount != null || item.recommendationCount != null);
  return (
    <div className={["post-rows", counted ? "" : "uncounted", lead === null ? "one-board" : ""].filter(Boolean).join(" ")}>
      <div className="post-row post-row-head" aria-hidden="true">
        {lead === null ? null : <span>{lead?.label ?? "게시판"}</span>}<span>제목</span><span>글쓴이</span><span className="number">시간</span>{counted ? <><span className="number">조회</span><span className="number">추천</span></> : null}
      </div>
      <ul aria-label={label}>
        {items.map((item) => {
          const current = item.id === currentId;
          return (
            <li className={current ? "post-row current" : "post-row"} key={`${item.kind}:${item.id}`}>
              {lead === null ? null : <span className="post-row-board">{lead ? lead.text(item) : boardLabel(item)}</span>}
              <span className="post-row-title">
                <Link to={item.href || `/posts/${item.id}`} aria-current={current ? "page" : undefined}>{item.title}</Link>
                <CommentCount count={item.commentCount} />
                <RowPhoto src={item.imageUrl} />
              </span>
              <span className="post-row-author">{authorLabel(item)}</span>
              <time className="number" dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time>
              {counted ? <>
                <span className="number"><Count name="조회" value={item.viewCount} /></span>
                <span className={(item.recommendationCount ?? 0) >= WELL_LIKED ? "number well-liked" : "number"}><Count name="추천" value={item.recommendationCount} /></span>
              </> : null}
            </li>
          );
        })}
      </ul>
    </div>
  );
}

export function PopularRows({ items, withDetails = false }: { items: PopularFeedItem[]; withDetails?: boolean }) {
  return (
    <ul className={withDetails ? "popular-rows" : "popular-rows two-columns"} aria-label="인기글 목록">
      {items.map((item) => (
        <li key={item.id}>
          <span className="popular-board">{boardLabel(item)}</span>
          <span className="popular-title"><Link to={`/posts/${item.id}`}>{item.title}</Link><CommentCount count={item.commentCount} /></span>
          {withDetails ? <span className="popular-meta">추천 {item.recommendationCount}<time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time></span> : null}
        </li>
      ))}
    </ul>
  );
}
