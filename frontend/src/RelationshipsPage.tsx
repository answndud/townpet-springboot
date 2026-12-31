import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { apiFetch, publicationApi } from "./api/client";
import AuthorName from "./components/AuthorName";
import BoardPage, { BoardHeading, ListState, ListTabs } from "./components/BoardPage";
import { useLoadMore } from "./hooks/useLoadMore";
import { formatDateOnly } from "./utils/date";

type Person = { memberId: string; nickname: string; createdAt: string };
const TABS = [["following", "팔로우한 회원"], ["blocked", "차단한 회원"]] as const;

/** Whom I follow or blocked. A blocked member's own profile cannot be opened, so it is undone here. */
export default function RelationshipsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const blocked = searchParams.get("list") === "blocked";
  const { items, error, loading, retry, more } = useLoadMore<Person>((cursor, signal) => apiFetch(`/api/v1/members/me/relationships?blocked=${blocked}${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ""}`, { signal }), [blocked]);
  const [undone, setUndone] = useState<string[]>([]);
  const [pending, setPending] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);
  const people = items.filter((person) => !undone.includes(`${blocked}:${person.memberId}`));
  async function undo(memberId: string) {
    if (pending) return;
    setPending(memberId); setFailed(false);
    try { await publicationApi.setRelationship(memberId, false, false); setUndone((current) => [...current, `${blocked}:${memberId}`]); }
    catch { setFailed(true); }
    finally { setPending(null); }
  }
  const action = blocked ? "차단 해제" : "팔로우 취소";
  return (
    <BoardPage>
      <BoardHeading title="팔로우·차단한 회원" note={blocked ? "서로의 글과 댓글이 보이지 않는 회원입니다." : "새 글을 모아 보는 회원입니다."} />
      <section aria-busy={loading}>
        <ListTabs label="회원 종류" tabs={TABS} value={blocked ? "blocked" : "following"} onChange={(next) => { setFailed(false); setSearchParams(next === "blocked" ? { list: next } : {}); }} />
        {failed ? <p className="form-error" role="alert">{blocked ? "차단을 풀지 못했습니다." : "팔로우를 취소하지 못했습니다."} 잠시 후 다시 시도해 주세요.</p> : null}
        <ListState loading={loading} error={error ? "회원 목록을 불러오지 못했습니다." : null} onRetry={retry} empty={people.length ? null : blocked ? "차단한 회원이 없습니다." : "팔로우한 회원이 없습니다."}>
          <ul className="entry-list" aria-label={blocked ? "차단한 회원" : "팔로우한 회원"}>
            {people.map((person) => (
              <li key={person.memberId}><p className="comment-meta">{blocked ? <strong>{person.nickname}</strong> : <AuthorName id={person.memberId} nickname={person.nickname} />}<time dateTime={person.createdAt}>{formatDateOnly(person.createdAt)}</time><button className="comment-action" type="button" disabled={Boolean(pending)} aria-label={`${person.nickname} ${action}`} onClick={() => void undo(person.memberId)}>{action}</button></p></li>
            ))}
          </ul>
        </ListState>
        {more}
      </section>
    </BoardPage>
  );
}
