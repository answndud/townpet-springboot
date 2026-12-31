import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { ApiError, notificationApi, type Notification } from "./api/client";
import BoardPage, { BoardHeading, ListState, ListTabs } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatListTime } from "./utils/date";

const TYPE_LABELS: Record<string, string> = { COMMENT: "댓글", REPLY: "답글", REACTION: "추천", SIGHTING: "제보", GATHERING: "모임", CARE: "돌봄", VOLUNTEER: "봉사", MARKETPLACE: "거래", INQUIRY: "문의", REPORT: "신고" };

export default function NotificationPage() {
  const navigate = useNavigate();
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [readingAll, setReadingAll] = useState(false);
  const [readingId, setReadingId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [readUpdates, setReadUpdates] = useState<Record<string, Notification>>({});
  const { data: loaded, error: requestError, loading, retry } = useAbortableRequest<{ items: Notification[]; unreadCount: number }>(
    (signal) => Promise.all([notificationApi.list(unreadOnly, signal), notificationApi.unreadCount(signal)]).then(([items, count]) => ({ items, unreadCount: count.count })),
    [unreadOnly],
  );
  const items = (loaded?.items ?? []).map((item) => readUpdates[item.id] ?? item);
  const unreadCount = Math.max(0, (loaded?.unreadCount ?? 0) - Object.keys(readUpdates).filter((id) => (loaded?.items ?? []).some((item) => item.id === id && !item.readAt)).length);
  const error = requestError instanceof ApiError && requestError.status === 401
    ? "로그인이 필요합니다."
    : requestError
      ? "알림을 불러오지 못했습니다."
      : null;

  useEffect(() => {
    if (requestError instanceof ApiError && requestError.status === 401) navigate("/login?next=/notifications", { replace: true });
  }, [navigate, requestError]);

  async function read(item: Notification) {
    if (readingId) return;
    // Only a page of this site: "//host" would lead to another one.
    const path = item.targetPath && /^\/(?!\/)/.test(item.targetPath) ? item.targetPath : null;
    if (item.readAt) { if (path) navigate(path); return; }
    setReadingId(item.id);
    setActionError(null);
    try {
      const updated = await notificationApi.markRead(item.id);
      setReadUpdates((current) => ({ ...current, [item.id]: updated }));
      if (path) navigate(path);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) navigate("/login?next=/notifications", { replace: true });
      else setActionError("알림을 읽음 처리하지 못했습니다.");
    } finally {
      setReadingId(null);
    }
  }

  async function readAll() {
    if (readingAll) return;
    setReadingAll(true);
    setActionError(null);
    try {
      await notificationApi.markAllRead();
      retry();
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) navigate("/login?next=/notifications", { replace: true });
      else setActionError("알림을 읽음 처리하지 못했습니다.");
    } finally {
      setReadingAll(false);
    }
  }

  return (
    <BoardPage>
      <BoardHeading title="알림" note={unreadCount ? `읽지 않은 알림 ${unreadCount}개` : undefined}>
        {unreadCount ? <button className="button button-soft" type="button" disabled={readingAll} onClick={() => void readAll()}>모두 읽음</button> : null}
      </BoardHeading>
      <section aria-busy={loading}>
        <ListTabs label="알림 종류" tabs={[["all", "전체"], ["unread", "읽지 않음"]]} value={unreadOnly ? "unread" : "all"} onChange={(value) => setUnreadOnly(value === "unread")} />
        {actionError ? <p className="list-state" role="alert">{actionError}</p> : null}
        <ListState loading={loading} loadingText="알림을 불러오는 중..." error={error} empty={items.length ? null : unreadOnly ? "읽지 않은 알림이 없습니다." : "아직 알림이 없습니다."}>
          <ul className="notice-rows" aria-label="알림 목록">
            {items.map((item) => (
              <li key={item.id}>
                <button className={item.readAt ? "read" : undefined} type="button" disabled={readingId === item.id} onClick={() => void read(item)}>
                  <span className="notice-kind">{TYPE_LABELS[item.type] ?? "소식"}</span>
                  <span><strong>{item.title}</strong>{item.readAt ? null : <span className="notice-new">안 읽음</span>}<span className="notice-body">{item.body}</span></span>
                  <time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time>
                </button>
              </li>
            ))}
          </ul>
        </ListState>
      </section>
    </BoardPage>
  );
}
