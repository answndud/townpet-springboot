import { useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { activityApi, type ActivityItem, type ContentKind } from "./api/client";
import BoardPage, { BoardHeading, DataRows, ListState } from "./components/BoardPage";
import MyPostsNav from "./components/MyPostsNav";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatListTime } from "./utils/date";

const KINDS: Record<ContentKind, string> = { MARKETPLACE: "거래", ADOPTION: "입양", LOST_FOUND: "찾습니다", HOSPITAL_REVIEW: "병원 후기", GATHERING: "모임", CARE_REQUEST: "돌봄", VOLUNTEER: "봉사", SIGHTING: "목격 제보" };
const STATUSES: Record<string, string> = {
  AVAILABLE: "거래 가능", SOLD: "거래 완료", COMPLETED: "완료", RESERVED: "예약·상담 중", OPEN: "모집 중", FULL: "마감", CLOSED: "종료", MATCHED: "진행 중", EXPIRED: "기간 지남",
  ACTIVE: "공개 중", RESOLVED: "찾음", ADOPTED: "입양 완료", CANCELLED: "취소", JOINED: "참여", PENDING: "답변 대기", ACCEPTED: "수락됨", DECLINED: "거절됨", WITHDRAWN: "신청 취소",
};

export default function MyActivityPage() {
  const [searchParams] = useSearchParams();
  const joined = searchParams.get("joined") === "true";
  const { data, error, loading, retry } = useAbortableRequest((signal) => activityApi.list(joined, signal), [joined]);
  const [more, setMore] = useState<ActivityItem[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [moreState, setMoreState] = useState<"idle" | "loading" | "failed">("idle");
  useEffect(() => { setMore([]); setMoreState("idle"); setCursor(data?.nextCursor ?? null); }, [data]);
  async function loadMore() {
    if (!cursor || moreState === "loading") return;
    setMoreState("loading");
    try {
      const page = await activityApi.list(joined, undefined, cursor);
      setMore((current) => [...current, ...page.items]);
      setCursor(page.nextCursor);
      setMoreState("idle");
    } catch { setMoreState("failed"); }
  }
  const items = [...(data?.items ?? []), ...more];
  const title = joined ? "신청·참여" : "거래·모임 등 내 글";
  return (
    <BoardPage>
      <BoardHeading title={title} note={joined ? "참여한 모임과 신청한 돌봄·봉사입니다." : "거래, 입양, 찾습니다, 모임, 돌봄, 봉사, 병원 후기에 올린 글입니다."} />
      <section aria-label={`${title} 목록`} aria-busy={loading}>
        <MyPostsNav current={joined ? "/my-activity?joined=true" : "/my-activity"} />
        <ListState loading={loading} loadingText="글을 불러오는 중..." error={error ? "글을 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : joined ? "아직 신청하거나 참여한 것이 없습니다." : "아직 올린 글이 없습니다."}>
          <DataRows label={title} lead={{ label: "게시판", width: "84px" }} columns={[{ label: "상태", width: "96px" }, { label: "시간", width: "64px", number: true }]}
            rows={items.map((item) => ({ key: item.id, href: item.targetPath, lead: KINDS[item.kind], title: item.title, cells: [STATUSES[item.status] ?? item.status, <time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time>] }))} />
        </ListState>
        {moreState === "failed" ? <p className="list-state" role="alert">글을 더 불러오지 못했습니다.</p> : null}
        {!loading && cursor ? <p className="list-more"><button className="button button-soft" type="button" disabled={moreState === "loading"} onClick={() => void loadMore()}>{moreState === "loading" ? "불러오는 중..." : "더 보기"}</button></p> : null}
      </section>
    </BoardPage>
  );
}
