import { useEffect, useRef, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { ApiError, lostFoundApi, type LostFoundAlert, type LostFoundAlertStatus, type LostFoundSighting } from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import AuthorName from "../../components/AuthorName";
import BoardSidebar from "../../components/BoardSidebar";
import ContactPartnerBox from "../../components/ContactPartnerBox";
import ContentComments from "../../components/ContentComments";
import PostTools from "../../components/PostTools";
import { SectionHeading } from "../../components/PostRows";
import { PublicationAttachments } from "../publication/components/PublicationAttachments";
import { EXAMPLE_NOTICE, postingError } from "../../utils/postingError";
import { useExampleMembers } from "../../hooks/useExampleMembers";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { formatDateTimeLong } from "../../utils/date";
import { setDynamicSeo } from "../../utils/seo";
import LostFoundRows, { animalKindLabel, AlertState } from "./LostFoundRows";
import SightingForm from "./SightingForm";
import SightingItem from "./SightingItem";
import { placeName } from "./regions";

const STATUS_CHANGES = {
  ACTIVE: { status: "ACTIVE", reopenReason: "추가 목격 제보" },
  RESOLVED: { status: "RESOLVED", resolutionOutcome: "보호자에게 인계됨" },
  CLOSED: { status: "CLOSED", closeReason: "제보 종료" },
} as const;

type Detail = { alert: LostFoundAlert; sightings: LostFoundSighting[] };

export default function LostFoundDetailPage() {
  const { alertId = "" } = useParams();
  const navigate = useNavigate();
  const { hash } = useLocation();
  const { status: authStatus, member } = useAuth();
  const examples = useExampleMembers();
  const { data, error: requestError, loading, retry } = useAbortableRequest<Detail>((signal) =>
    Promise.all([lostFoundApi.detail(alertId, signal), lostFoundApi.sightings(alertId, 50, signal)])
      .then(([alert, sightings]) => ({ alert, sightings })), [alertId]);
  const { data: others } = useAbortableRequest((signal) => lostFoundApi.list({ limit: 6 }, signal), [alertId]);
  const [changing, setChanging] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const report = useRef<HTMLElement>(null);
  const alert = data?.alert ?? null;
  const loadError = !requestError ? null
    : requestError instanceof ApiError && requestError.status === 404 ? "글을 찾을 수 없습니다." : "글을 불러오지 못했습니다.";

  useEffect(() => { setNotice(null); setActionError(null); }, [alertId]);
  useEffect(() => {
    if (alert) setDynamicSeo({ title: alert.title, description: alert.description, canonicalPath: `/lost-found/${alert.id}` });
    else if (loadError) setDynamicSeo({ title: "페이지를 찾을 수 없습니다", description: loadError, canonicalPath: `/lost-found/${alertId}`, indexable: false });
  }, [alert, alertId, loadError]);
  // The form exists only after the alert is loaded, so the browser cannot follow the address by itself.
  useEffect(() => { if (alert && hash === "#report") report.current?.scrollIntoView?.(); }, [alert, hash]);

  async function changeStatus(status: LostFoundAlertStatus) {
    if (!alert || changing) return;
    setChanging(true);
    setActionError(null);
    try {
      await lostFoundApi.changeStatus(alert.id, STATUS_CHANGES[status]);
      retry();
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) { navigate(`/login?next=/lost-found/${alert.id}`); return; }
      setActionError(postingError(error, "상태를 변경하지 못했습니다."));
    } finally {
      setChanging(false);
    }
  }

  async function copyLink() {
    try {
      await navigator.clipboard.writeText(`${window.location.origin}/lost-found/${alertId}`);
      setNotice("링크를 복사했습니다.");
    } catch {
      setNotice("링크를 복사하지 못했습니다. 주소창의 주소를 복사해 주세요.");
    }
  }

  if (loading) return <main className="page"><p className="list-state" role="status">글을 불러오는 중...</p></main>;
  if (!alert) return <main className="page"><h1>{loadError ?? "글을 찾을 수 없습니다."}</h1><p className="list-state"><Link className="button button-soft" to="/lost-found">찾습니다 목록</Link></p></main>;

  const owner = member?.role === "MEMBER" && member.id === alert.reporterMemberId;
  const active = alert.status === "ACTIVE";
  const example = examples.has(alert.reporterMemberId);
  const reportable = active && !example && member?.role !== "MODERATOR";
  const sightings = data?.sightings ?? [];
  const otherAlerts = (others?.items ?? []).filter((item) => item.id !== alert.id).slice(0, 5);

  return (
    <main className="page board-layout">
      <div className="board-main">
        <article className="post">
          <header className="post-header">
            <Link className="post-board" to="/lost-found">찾습니다</Link>
            <h1>{alert.title}</h1>
            <p className="post-meta"><AuthorName id={alert.reporterMemberId} nickname={alert.reporterNickname} /><time dateTime={alert.createdAt}>{formatDateTimeLong(alert.createdAt)}</time><span>제보 {sightings.length}</span></p>
          </header>
          <dl className="fact-list">
            <div><dt>상태</dt><dd><AlertState alert={alert} /></dd></div>
            {animalKindLabel(alert.animalKind) ? <div><dt>동물</dt><dd>{animalKindLabel(alert.animalKind)}</dd></div> : null}
            <div><dt>{alert.kind === "LOST" ? "마지막 장소" : "발견 장소"}</dt><dd>{placeName(alert)}</dd></div>
            <div><dt>{alert.kind === "LOST" ? "마지막 시각" : "발견 시각"}</dt><dd>{formatDateTimeLong(alert.lastSeenAt)}</dd></div>
          </dl>
          <div className="post-body">{alert.description}</div>
          <PublicationAttachments kind="LOST_FOUND" id={alert.id} />
          <div className="post-actions post-actions-start">
            {reportable ? <a className="button button-primary" href="#report" onClick={(event) => { event.preventDefault(); report.current?.scrollIntoView?.(); }}>목격 제보하기</a> : null}
            <button className="button button-soft" type="button" onClick={() => void copyLink()}>링크 복사</button>
            {owner && active ? <button className="button button-soft" type="button" disabled={changing} onClick={() => void changeStatus("RESOLVED")}>찾았어요</button> : null}
            {owner && !active ? <button className="button button-soft" type="button" disabled={changing} onClick={() => void changeStatus("ACTIVE")}>다시 찾기</button> : null}
            {owner && alert.status !== "CLOSED" ? <button className="button button-danger" type="button" disabled={changing} onClick={() => { if (window.confirm("이 글을 종료할까요? 목록에서 빠지고 제보를 받지 않습니다. 나중에 다시 찾기를 누르면 이어집니다.")) void changeStatus("CLOSED"); }}>글 종료</button> : null}
          </div>
          {example ? <p className="post-note" role="note">{EXAMPLE_NOTICE}</p> : null}
          {notice ? <p className="action-notice" role="status">{notice}</p> : null}
          {actionError ? <p className="form-error" role="alert">{actionError}</p> : null}
          {member?.role === "MEMBER" && !example && active ? <ContactPartnerBox key={alert.id} kind="LOST_FOUND" id={alert.id} owner={owner} /> : null}
          <PostTools kind="LOST_FOUND" id={alert.id} path={`/lost-found/${alert.id}`} authorMemberId={alert.reporterMemberId} editable={active} onRemoved={() => navigate("/lost-found", { replace: true })} />
        </article>

        <section>
          <SectionHeading title={<>목격 제보 <span className="comment-count">{sightings.length}</span></>} />
          {sightings.length ? (
            <ul className="sighting-list">
              {sightings.map((sighting) => (
                <SightingItem key={sighting.id} alert={alert} sighting={sighting} onChanged={retry} />
              ))}
            </ul>
          ) : <p className="list-state">아직 제보가 없습니다.</p>}
        </section>

        {reportable ? (
          <section className="form-box" id="report" ref={report}>
            <h2>목격 제보하기</h2>
            {member ? <SightingForm key={alert.id} alert={alert} onSubmitted={() => { setNotice("제보를 등록했습니다."); retry(); }} />
              : authStatus === "loading" ? null
                : <div className="form-submit"><p>로그인하면 동네를 골라 바로 제보할 수 있어요.</p><Link className="button button-primary" to={`/login?next=/lost-found/${alert.id}/sightings/new`}>로그인하고 제보하기</Link></div>}
          </section>
        ) : null}

        <ContentComments kind="LOST_FOUND" id={alert.id} authorId={alert.reporterMemberId} path={`/lost-found/${alert.id}`} />

        {otherAlerts.length ? <section><SectionHeading title="다른 찾습니다 글" href="/lost-found" more="목록" /><LostFoundRows alerts={otherAlerts} /></section> : null}
      </div>
      <BoardSidebar />
    </main>
  );
}
