import { useEffect } from "react";
import { Link, useParams } from "react-router-dom";
import { noticeApi, type Notice } from "./api/client";
import BoardPage, { BoardHeading, DataRows, ListState, PostHeader } from "./components/BoardPage";
import PageState from "./components/PageState";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateOnly, formatListTime } from "./utils/date";
import { setDynamicSeo } from "./utils/seo";

export function NoticeListPage() {
  const { data, error, loading, retry } = useAbortableRequest<Notice[]>((signal) => noticeApi.list(signal), []);
  return (
    <BoardPage>
      <BoardHeading title="공지" />
      <section className="ruled-list" aria-label="공지 목록" aria-busy={loading}>
        <ListState loading={loading} error={error ? "공지를 불러오지 못했습니다." : null} onRetry={retry} empty={data?.length ? null : "아직 공지가 없습니다."}>
          <DataRows label="공지 목록" columns={[{ label: "시간", width: "72px", number: true }]}
            rows={(data ?? []).map((item) => ({ key: item.id, href: `/notices/${item.id}`, title: item.title, cells: [<time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time>] }))} />
        </ListState>
      </section>
    </BoardPage>
  );
}

export function NoticeDetailPage() {
  const { noticeId = "" } = useParams();
  const { data: item, error } = useAbortableRequest<Notice>((signal) => noticeApi.detail(noticeId, signal), [noticeId]);
  useEffect(() => {
    if (item) setDynamicSeo({ title: item.title, description: item.body.slice(0, 150), canonicalPath: `/notices/${item.id}`, type: "article" });
  }, [item]);
  if (error) return <PageState message="공지를 찾을 수 없습니다. 내려간 공지일 수 있습니다."><Link className="button button-soft" to="/notices">공지 목록</Link></PageState>;
  if (!item) return <PageState loading message="공지를 불러오는 중..." />;
  return (
    <BoardPage>
      <article className="post">
        <PostHeader board={{ label: "공지", href: "/notices" }} title={item.title} meta={<><span>운영자</span><time dateTime={item.createdAt}>{formatDateOnly(item.createdAt)}</time></>} />
        <div className="post-body">{item.body}</div>
      </article>
    </BoardPage>
  );
}
