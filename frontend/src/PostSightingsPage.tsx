import { Link, useParams } from "react-router-dom";
import { ApiError, lostFoundApi, type LostFoundAlert, type LostFoundSighting } from "./api/client";
import BoardPage, { ListState, PostHeader } from "./components/BoardPage";
import PageState from "./components/PageState";
import { approximateArea } from "./features/lostfound/regions";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTimeLong } from "./utils/date";

export default function PostSightingsPage() {
  const { publicationId = "" } = useParams();
  const { data, error: requestError, loading } = useAbortableRequest<{ alert: LostFoundAlert; sightings: LostFoundSighting[] }>((signal) => Promise.all([lostFoundApi.detail(publicationId, signal), lostFoundApi.sightings(publicationId, 20, signal)]).then(([alert, sightings]) => ({ alert, sightings })), [publicationId]);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "게시글 또는 목격 기록을 찾을 수 없습니다." : requestError ? "목격 기록을 불러오지 못했습니다." : null;
  if (error) return <PageState message={error}><Link className="button button-soft" to="/lost-found">찾습니다 목록</Link></PageState>;
  if (!data || loading) return <PageState loading message="목격 제보를 불러오는 중..." />;
  const { alert, sightings } = data;
  return (
    <BoardPage>
      <PostHeader board={{ label: "찾습니다", href: "/lost-found" }} title={`${alert.title} 목격 제보`} meta={<span>제보 {sightings.length}</span>} />
      <section>
        <ListState loading={false} empty={sightings.length ? null : "아직 제보가 없습니다."}>
          <ul className="sighting-list" aria-label="목격 제보 목록">
            {sightings.map((item) => (
              <li key={item.id}>
                <p className="comment-meta"><strong>{approximateArea(item.approximateLocation)}</strong><span>{item.reporterNickname ?? "회원"}</span><time dateTime={item.seenAt}>{formatDateTimeLong(item.seenAt)}</time></p>
                <p>{item.description}</p>
              </li>
            ))}
          </ul>
        </ListState>
      </section>
      <div className="post-actions post-actions-start"><Link className="button button-soft" to={`/lost-found/${alert.id}`}>찾습니다 글로</Link></div>
    </BoardPage>
  );
}
