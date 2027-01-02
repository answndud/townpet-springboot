import { useEffect, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { apiMutate, ApiError, memberApi, publicationApi, type ActivityItem, type PublicMember, type PublicMemberComment, type PublicMemberPublication, type PublicMemberReaction, type Relationship } from "./api/client";
import { useAuth } from "./auth/AuthContext";
import BoardPage, { BoardHeading, DataRows, ListState, ListTabs, type DataRow } from "./components/BoardPage";
import PageState from "./components/PageState";
import PetList from "./components/PetList";
import { ReportForm } from "./components/ReportForm";
import { SectionHeading } from "./components/PostRows";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { activityStatus, KINDS } from "./MyActivityPage";
import { formatListTime } from "./utils/date";

type ActivityTab = "posts" | "trades" | "comments" | "reactions";
const ACTIVITY_TABS = [["posts", "쓴 글"], ["trades", "거래·입양·모임"], ["comments", "댓글"], ["reactions", "추천"]] as const;
type Activity = PublicMemberPublication[] | ActivityItem[] | PublicMemberComment[] | PublicMemberReaction[];

export default function PublicMemberProfilePage() {
  const { memberId = "" } = useParams();
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const { member: viewer, status: authStatus } = useAuth();
  const { data: loaded, error: profileError, loading: profileLoading } = useAbortableRequest<{ memberId: string; profile: PublicMember }>((signal) => memberApi.profile(memberId, signal).then((result) => ({ memberId, profile: result })), [memberId]);
  // Right after navigating between members the previous profile is still loaded; its flags must not apply to the next one.
  const profile = loaded?.memberId === memberId ? loaded.profile : null;
  const [tab, setTab] = useState<ActivityTab>(searchParams.get("tab") === "comments" ? "comments" : "posts");
  // Posts are the default tab, so load them alongside the profile; other tabs wait until the profile says they are public.
  // A known guest only gets 401 here, so skip the early request; "loading" must count as visible or signing in would load twice.
  const tabVisible = tab === "posts" ? profile?.showPublicPosts ?? authStatus !== "anonymous" : tab === "trades" ? profile?.showPublicPosts ?? false : tab === "comments" ? viewer?.id === memberId || (profile?.showPublicComments ?? false) : profile?.showPublicReactions ?? false;
  const { data: activity, loading: activityLoading, retry: reloadActivity } = useAbortableRequest<Activity>((signal) => !tabVisible ? Promise.resolve([] as Activity) : tab === "posts" ? memberApi.publicPublications(memberId, signal) : tab === "trades" ? memberApi.publicPosts(memberId, signal) : tab === "comments" ? memberApi.publicComments(memberId, signal) : memberApi.publicReactions(memberId, signal), [memberId, tab, tabVisible]);
  const { data: relationship, retry: reloadRelationship } = useAbortableRequest<Relationship | null>((signal) => viewer?.role === "MEMBER" && viewer.id !== memberId ? publicationApi.relationship(memberId, signal) : Promise.resolve(null), [viewer?.id, viewer?.role, memberId]);
  const [saving, setSaving] = useState(false);
  const [toggleError, setToggleError] = useState<string | null>(null);
  const [reporting, setReporting] = useState(false);
  const [reportMessage, setReportMessage] = useState<string | null>(null);
  useEffect(() => { setReporting(false); setReportMessage(null); setToggleError(null); }, [memberId]);
  const error = profileError instanceof ApiError && profileError.status === 401 ? "로그인이 필요합니다." : profileError instanceof ApiError && profileError.status === 404 ? "존재하지 않는 회원입니다." : profileError ? "프로필을 불러오지 못했습니다." : null;
  useEffect(() => {
    if (profileError instanceof ApiError && profileError.status === 401) navigate(`/login?next=/members/${encodeURIComponent(memberId)}`, { replace: true });
  }, [memberId, navigate, profileError]);
  if (error) return <PageState message={error}><Link className="button button-soft" to="/">홈으로</Link></PageState>;
  if (!profile || profileLoading) return <PageState loading message="프로필을 불러오는 중..." />;
  const ownProfile = viewer?.id === profile.id;
  async function toggle(kind: "following" | "blocking") {
    if (!relationship || saving) return;
    const next = { following: kind === "following" ? !relationship.following : relationship.following, blocking: kind === "blocking" ? !relationship.blocking : relationship.blocking };
    setSaving(true); setToggleError(null);
    try { await publicationApi.setRelationship(memberId, next.following, next.blocking); reloadRelationship(); }
    catch (requestError) { if (requestError instanceof ApiError && requestError.status === 401) navigate(`/login?next=/members/${memberId}`, { replace: true }); else setToggleError("팔로우나 차단을 바꾸지 못했습니다. 잠시 후 다시 시도해 주세요."); }
    finally { setSaving(false); }
  }
  /** The post may be closed to the member by now, so its own page is not the only place to do this. */
  async function deleteComment({ id, version }: PublicMemberComment) {
    if (saving || !window.confirm("이 댓글을 지울까요? 되돌릴 수 없습니다.")) return;
    setSaving(true); setToggleError(null);
    try {
      await apiMutate(`/api/comments/${encodeURIComponent(id)}`, { method: "DELETE", headers: { "content-type": "application/json" }, body: JSON.stringify({ version }) });
      reloadActivity();
    } catch { setToggleError("댓글을 지우지 못했습니다. 화면을 새로고침한 뒤 다시 시도해 주세요."); }
    finally { setSaving(false); }
  }
  const time = (value: string) => <time dateTime={value}>{formatListTime(value)}</time>;
  const rows: DataRow[] = !activity || !tabVisible ? []
    : tab === "posts" ? (activity as PublicMemberPublication[]).map((item) => ({ key: item.id, href: `/posts/${item.id}`, title: item.title, cells: [time(item.createdAt)] }))
      : tab === "trades" ? (activity as ActivityItem[]).map((item) => ({ key: item.id, href: item.targetPath, lead: KINDS[item.kind], title: item.title, cells: [activityStatus(item), time(item.createdAt)] }))
      : tab === "comments" ? (activity as PublicMemberComment[]).map((item) => ({ key: item.id, href: `${item.path}#comments`, title: item.body, cells: [time(item.createdAt), ownProfile ? <button className="comment-action comment-action-danger" type="button" aria-label={`댓글 삭제: ${item.body}`} disabled={saving} onClick={() => void deleteComment(item)}>삭제</button> : null] }))
        : (activity as PublicMemberReaction[]).map((item) => ({ key: `${item.publicationId}-${item.createdAt}`, href: `/posts/${item.publicationId}`, title: item.title, cells: [time(item.createdAt)] }));
  return (
    <BoardPage>
      <BoardHeading title={`${profile.nickname}님의 프로필`} note={profile.bio || "아직 소개가 없습니다."}>
        {relationship && !ownProfile ? (
          <div className="post-actions">
            <button className="button button-primary" type="button" disabled={saving} aria-pressed={relationship.following} onClick={() => void toggle("following")}>{relationship.following ? "팔로우 취소" : "팔로우"}</button>
            <button className="button button-soft" type="button" disabled={saving} aria-pressed={relationship.blocking} onClick={() => void toggle("blocking")}>{relationship.blocking ? "차단 해제" : "차단"}</button>
            <button className="button button-soft" type="button" aria-expanded={reporting} onClick={() => setReporting((current) => !current)}>신고</button>
          </div>
        ) : null}
      </BoardHeading>
      {toggleError ? <p className="form-error" role="alert">{toggleError}</p> : null}
      {reportMessage ? <p className="action-notice start" role="status">{reportMessage}</p> : null}
      {reporting && relationship && !ownProfile ? <ReportForm heading={<h2>회원 신고</h2>} targetType="MEMBER" targetId={memberId} targetName="회원" onMessage={setReportMessage} onClose={() => setReporting(false)} /> : null}
      <section>
        <SectionHeading title="반려동물" />
        {profile.showPublicPets ? <PetList pets={profile.pets} /> : <p className="section-note">공개하지 않았습니다.</p>}
      </section>
      <section aria-label="회원 활동" aria-busy={activityLoading}>
        <ListTabs label="활동 종류" tabs={ACTIVITY_TABS} value={tab} onChange={setTab} />
        <ListState loading={tabVisible && activityLoading} loadingText="불러오는 중..." empty={!tabVisible ? "공개하지 않은 활동입니다." : rows.length ? null : "아직 활동이 없습니다."}>
          <DataRows label="회원 활동 목록" title={tab === "comments" ? "댓글" : "제목"} lead={tab === "trades" ? { label: "게시판", width: "64px" } : undefined} columns={[...(tab === "trades" ? [{ label: "상태", width: "96px" }] : []), { label: "시간", width: "64px", number: true }, ...(tab === "comments" && ownProfile ? [{ label: "관리", width: "72px" }] : [])]} rows={rows} />
        </ListState>
      </section>
    </BoardPage>
  );
}
