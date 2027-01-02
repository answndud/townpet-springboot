import { Link, Navigate, Route, Routes, useLocation, useNavigate, useParams } from "react-router-dom";
import { lazy, ReactNode, Suspense, useEffect, useRef, useState } from "react";
import { NOTIFICATIONS_READ, notificationApi, usageApi } from "./api/client";
import HomeFeedPage from "./HomeFeedPage";
import { useKeptScroll } from "./hooks/useKeptScroll";
import { AuthProvider, useAuth } from "./auth/AuthContext";
import BoardNav, { CurrentBoardProvider } from "./components/BoardNav";
import ErrorBoundary from "./components/ErrorBoundary";
import PageState from "./components/PageState";
import PinnedNotices from "./components/PinnedNotices";
import { installPerformanceObservers, recordRouteTiming } from "./utils/performance";
import { useNextQuery } from "./utils/nextPath";
import { applySeo } from "./utils/routeSeo";

const LoginPage = lazy(() => import("./LoginPage"));
const PasswordResetPage = lazy(() => import("./PasswordResetPage"));
const VerifyEmailPage = lazy(() => import("./VerifyEmailPage"));
const LegalPage = lazy(() => import("./LegalPage"));
const SignUpPage = lazy(() => import("./SignUpPage"));
const OnboardingPage = lazy(() => import("./OnboardingPage"));
const UnsubscribePage = lazy(() => import("./UnsubscribePage"));
const ProfilePage = lazy(() => import("./ProfilePage"));
const NotificationPage = lazy(() => import("./NotificationPage"));
const AdminPoliciesPage = lazy(() => import("./AdminPoliciesPage"));
const AdminRecentPage = lazy(() => import("./AdminRecentPage"));
const AdminReportsPage = lazy(() => import("./AdminReportsPage"));
const AdminCommentModerationPage = lazy(() => import("./AdminCommentModerationPage"));
const AdminPostingRulesPage = lazy(() => import("./AdminPostingRulesPage"));
const AdminHiddenPostsPage = lazy(() => import("./AdminHiddenPostsPage"));
const AdminHomePage = lazy(() => import("./AdminHomePage"));
const MfaPage = lazy(() => import("./MfaPage"));
const AdminClientErrorsPage = lazy(() => import("./AdminClientErrorsPage"));
const AdminPasswordPage = lazy(() => import("./AdminPasswordPage"));
const AdminAuthAuditsPage = lazy(() => import("./AdminAuthAuditsPage"));
const AdminCorrectionPage = lazy(() => import("./AdminCorrectionPage"));
const AdminModerationLogsPage = lazy(() => import("./AdminModerationLogsPage"));
const AdminBreedsPage = lazy(() => import("./AdminBreedsPage"));
const AdminPersonalizationPage = lazy(() => import("./AdminPersonalizationPage"));
const AdminMembersPage = lazy(() => import("./AdminMembersPage"));
const AdminMemberPage = lazy(() => import("./AdminMemberPage"));
const PublicMemberProfilePage = lazy(() => import("./PublicMemberProfilePage"));
const PublicationCreatePage = lazy(() => import("./features/publication/PublicationCreatePage"));
const PublicationDetailPage = lazy(() => import("./features/publication/PublicationDetailPage"));
const PublicationEditPage = lazy(() => import("./features/publication/PublicationEditPage"));
const AnimalCommunityPage = lazy(() => import("./features/community/AnimalCommunityPage"));
const CommonBoardPage = lazy(() => import("./features/community/AnimalCommunityPage").then(({ CommonBoardPage }) => ({ default: CommonBoardPage })));
const GuestPublicationCreatePage = lazy(() => import("./features/publication/GuestPublicationCreatePage"));
const MarketplaceDetailPage = lazy(() => import("./features/marketplace/MarketplacePages").then(({ MarketplaceDetailPage }) => ({ default: MarketplaceDetailPage })));
const MarketplaceFormPage = lazy(() => import("./features/marketplace/MarketplacePages").then(({ MarketplaceFormPage }) => ({ default: MarketplaceFormPage })));
const MarketplaceListPage = lazy(() => import("./features/marketplace/MarketplacePages").then(({ MarketplaceListPage }) => ({ default: MarketplaceListPage })));
const LostFoundAlertEditPage = lazy(() => import("./features/lostfound/LostFoundPages").then(({ LostFoundAlertEditPage }) => ({ default: LostFoundAlertEditPage })));
const LostFoundAlertFormPage = lazy(() => import("./features/lostfound/LostFoundPages").then(({ LostFoundAlertFormPage }) => ({ default: LostFoundAlertFormPage })));
const LostFoundDetailPage = lazy(() => import("./features/lostfound/LostFoundDetailPage"));
const LostFoundExactLocationPage = lazy(() => import("./features/lostfound/LostFoundPages").then(({ LostFoundExactLocationPage }) => ({ default: LostFoundExactLocationPage })));
const LostFoundListPage = lazy(() => import("./features/lostfound/LostFoundPages").then(({ LostFoundListPage }) => ({ default: LostFoundListPage })));
const LocalCareDetailPage = lazy(() => import("./features/localcare/LocalCarePages").then(({ LocalCareDetailPage }) => ({ default: LocalCareDetailPage })));
const LocalCareListPage = lazy(() => import("./features/localcare/LocalCarePages").then(({ LocalCareListPage }) => ({ default: LocalCareListPage })));
const GatheringEditPage = lazy(() => import("./features/gathering/GatheringPages").then(({ GatheringEditPage }) => ({ default: GatheringEditPage })));
const GatheringFormPage = lazy(() => import("./features/gathering/GatheringPages").then(({ GatheringFormPage }) => ({ default: GatheringFormPage })));
const GatheringDetailPage = lazy(() => import("./features/gathering/GatheringPages").then(({ GatheringDetailPage }) => ({ default: GatheringDetailPage })));
const GatheringListPage = lazy(() => import("./features/gathering/GatheringPages").then(({ GatheringListPage }) => ({ default: GatheringListPage })));
const AdminGuidesPage = lazy(() => import("./AdminGuidesPage"));
const AdminNeighborhoodsPage = lazy(() => import("./AdminNeighborhoodsPage"));
const AdminNoticesPage = lazy(() => import("./AdminNoticesPage"));
const NoticeListPage = lazy(() => import("./NoticePages").then(({ NoticeListPage }) => ({ default: NoticeListPage })));
const NoticeDetailPage = lazy(() => import("./NoticePages").then(({ NoticeDetailPage }) => ({ default: NoticeDetailPage })));
const FollowingPage = lazy(() => import("./FollowingPage"));
const MyInquiriesPage = lazy(() => import("./MyInquiriesPage"));
const RelationshipsPage = lazy(() => import("./RelationshipsPage"));
const MyActivityPage = lazy(() => import("./MyActivityPage"));
const PersonalPostsPage = lazy(() => import("./features/publication/PersonalPostsPage"));
const SearchPage = lazy(() => import("./features/publication/SearchPage"));
const ContactPage = lazy(() => import("./ContactPage"));
const AdoptionEditPage = lazy(() => import("./AdoptionCreatePage").then(({ AdoptionEditPage }) => ({ default: AdoptionEditPage })));
const AdoptionCreatePage = lazy(() => import("./AdoptionCreatePage"));
const AdoptionDetailPage = lazy(() => import("./AdoptionDetailPage"));
const TownLandingPage = lazy(() => import("./TownLandingPage"));
const BreedLoungePage = lazy(() => import("./BreedLoungePage"));
const NeighborhoodMapPage = lazy(() => import("./NeighborhoodMapPage"));
const PostSightingsPage = lazy(() => import("./PostSightingsPage"));
const BestPage = lazy(() => import("./BestPage"));
const CareEditPage = lazy(() => import("./features/care/CarePages").then(({ CareEditPage }) => ({ default: CareEditPage })));
const CareFormPage = lazy(() => import("./features/care/CarePages").then(({ CareFormPage }) => ({ default: CareFormPage })));
const CareDetailPage = lazy(() => import("./features/care/CarePages").then(({ CareDetailPage }) => ({ default: CareDetailPage })));
const CareListPage = lazy(() => import("./features/care/CarePages").then(({ CareListPage }) => ({ default: CareListPage })));
const VolunteerListPage = lazy(() => import("./features/welfare/VolunteerPages").then(({ VolunteerListPage }) => ({ default: VolunteerListPage })));
const VolunteerDetailPage = lazy(() => import("./features/welfare/VolunteerPages").then(({ VolunteerDetailPage }) => ({ default: VolunteerDetailPage })));
const VolunteerFormPage = lazy(() => import("./features/welfare/VolunteerPages").then(({ VolunteerFormPage }) => ({ default: VolunteerFormPage })));
const VolunteerEditPage = lazy(() => import("./features/welfare/VolunteerPages").then(({ VolunteerEditPage }) => ({ default: VolunteerEditPage })));
const ReviewsPage = lazy(() => import("./features/community/ReviewsPage"));
const HospitalReviewListPage = lazy(() => import("./features/welfare/HospitalReviewPages").then(({ HospitalReviewListPage }) => ({ default: HospitalReviewListPage })));
const HospitalReviewDetailPage = lazy(() => import("./features/welfare/HospitalReviewPages").then(({ HospitalReviewDetailPage }) => ({ default: HospitalReviewDetailPage })));
const HospitalReviewFormPage = lazy(() => import("./features/welfare/HospitalReviewPages").then(({ HospitalReviewFormPage }) => ({ default: HospitalReviewFormPage })));
const HospitalReviewEditPage = lazy(() => import("./features/welfare/HospitalReviewPages").then(({ HospitalReviewEditPage }) => ({ default: HospitalReviewEditPage })));

const COMMON_BOARD_CODES = new Set(["all", "adoption", "lost-found", "hospital-reviews", "gatherings", "marketplace", "care", "volunteer"]);

const MEMBER_ACCOUNT_LINKS = [
  ["내 프로필", "/profile"],
  ["알림", "/notifications"],
] as const;

function SearchIcon() {
  return <svg width="20" height="20" viewBox="0 0 20 20" aria-hidden="true" focusable="false"><circle cx="9" cy="9" r="6" fill="none" stroke="currentColor" strokeWidth="1.8" /><path d="M13.5 13.5 18 18" stroke="currentColor" strokeWidth="1.8" /></svg>;
}

/** Asked for when the member is known and after notifications are read, not on every page. */
function useUnreadCount(memberId: string | null) {
  const [count, setCount] = useState(0);
  useEffect(() => {
    setCount(0);
    if (!memberId) return;
    let controller = new AbortController();
    function load() {
      controller.abort();
      const current = controller = new AbortController();
      notificationApi.unreadCount(current.signal).then((result) => { if (!current.signal.aborted) setCount(result.count); }).catch(() => undefined);
    }
    load();
    window.addEventListener(NOTIFICATIONS_READ, load);
    return () => { controller.abort(); window.removeEventListener(NOTIFICATIONS_READ, load); };
  }, [memberId]);
  return count;
}

function UnreadCount({ count }: { count: number }) {
  return count ? <span className="unread-count"><span className="visually-hidden">읽지 않은 알림 </span>{count > 99 ? "99+" : count}</span> : null;
}

function Header() {
  const { status, member, signOut } = useAuth();
  const next = useNextQuery();
  const navigate = useNavigate();
  const location = useLocation();
  const [logoutError, setLogoutError] = useState<string | null>(null);
  const [loggingOut, setLoggingOut] = useState(false);
  const [accountOpen, setAccountOpen] = useState(false);
  const [searchOpen, setSearchOpen] = useState(false);
  const header = useRef<HTMLElement>(null);
  const accountButton = useRef<HTMLButtonElement>(null);
  const searchInput = useRef<HTMLInputElement>(null);
  const authenticated = status === "authenticated" && member;
  const unread = useUnreadCount(member?.id ?? null);
  const query = location.pathname === "/" ? new URLSearchParams(location.search).get("q") ?? "" : "";
  // Close on navigation while rendering: an effect runs after the new page is on screen and would shut a menu opened in between.
  const locationKey = `${location.pathname}${location.search}`;
  const [panelLocation, setPanelLocation] = useState(locationKey);
  if (panelLocation !== locationKey) { setPanelLocation(locationKey); setAccountOpen(false); setSearchOpen(false); }
  useEffect(() => { if (searchOpen) searchInput.current?.focus(); }, [searchOpen]);
  useEffect(() => {
    if (!accountOpen) return;
    const container = header.current?.querySelector<HTMLElement>("#account-navigation");
    container?.querySelector<HTMLElement>("a,button")?.focus();
    function keydown(event: globalThis.KeyboardEvent) {
      if (event.key === "Escape") { setAccountOpen(false); accountButton.current?.focus(); }
      if (event.key === "Tab" && container) {
        const items = Array.from(container.querySelectorAll<HTMLElement>("a,button"));
        const first = items[0], last = items.at(-1);
        if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus(); }
        else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus(); }
      }
    }
    function outside(event: PointerEvent) { if (!header.current?.contains(event.target as Node)) setAccountOpen(false); }
    document.addEventListener("keydown", keydown);
    document.addEventListener("pointerdown", outside);
    return () => { document.removeEventListener("keydown", keydown); document.removeEventListener("pointerdown", outside); };
  }, [accountOpen]);
  return <header ref={header} className="site-header">
    <div className="header-inner">
      <Link className="brand" to="/" aria-label="TownPet 홈으로 이동">TownPet</Link>
      <form key={query} id="site-search" className={searchOpen ? "site-search open" : "site-search"} role="search" onSubmit={(event) => {
        event.preventDefault();
        const value = String(new FormData(event.currentTarget).get("q") ?? "").trim();
        if (value) usageApi.search(value);
        navigate(value ? `/?q=${encodeURIComponent(value)}` : "/");
      }}>
        <input ref={searchInput} type="search" name="q" aria-label="글 검색" placeholder="제목, 내용 검색" maxLength={80} defaultValue={query} />
        <button type="submit" aria-label="검색"><SearchIcon /></button>
      </form>
      <div className="header-account">
        <button className="search-toggle" type="button" aria-label={searchOpen ? "검색창 닫기" : "검색창 열기"} aria-expanded={searchOpen} aria-controls="site-search" onClick={() => setSearchOpen((current) => !current)}><SearchIcon /></button>
        {authenticated ? <button ref={accountButton} className="account-toggle" type="button" aria-expanded={accountOpen} aria-controls="account-navigation" onClick={() => setAccountOpen((current) => !current)}>내 계정<UnreadCount count={unread} /></button> : <Link className="account-login" to={`/login${next}`} data-testid="header-login-link-home">로그인</Link>}
        {/* Until the role is known only the button's space is held, so the header does not shift. */}
        {status === "loading"
          ? <span className="button button-primary" aria-hidden="true" style={{ visibility: "hidden" }}>글쓰기</span>
          : member?.role !== "MODERATOR" ? <Link className="button button-primary" to={member?.role === "MEMBER" ? "/posts/new" : "/guest/posts/new"}>글쓰기</Link> : null}
      </div>
    </div>
    {accountOpen && authenticated ? <nav id="account-navigation" className="account-navigation" aria-label="내 계정">
      {MEMBER_ACCOUNT_LINKS.map(([label,href]) => <Link key={href} to={href}>{label}{href === "/notifications" ? <UnreadCount count={unread} /> : null}</Link>)}
      {member.role === "MEMBER" ? <><Link to="/my-posts">내 글</Link><Link to="/saved">저장한 글</Link></> : null}
      {member.role === "MODERATOR" ? <Link to="/admin">운영 콘솔</Link> : null}
      <button className="account-logout" type="button" disabled={loggingOut} onClick={async () => {
        setLoggingOut(true); setLogoutError(null);
        try { await signOut(); setAccountOpen(false); }
        catch { setLogoutError("로그아웃 실패"); }
        finally { setLoggingOut(false); }
      }}>{loggingOut ? "로그아웃 중…" : "로그아웃"}</button>
      {logoutError ? <p className="form-error" role="alert">{logoutError}</p> : null}
    </nav> : null}
    <BoardNav />
  </header>;
}

function Footer() {
  return (
    <footer className="site-footer">
      <div className="header-inner">
        <p>처음 오신 분을 위한 예시 글이 섞여 있습니다</p>
        <nav aria-label="서비스 안내">
          <Link to="/notices">공지</Link>
          <Link to="/contact">문의하기</Link>
          <Link to="/rules">운영 원칙</Link>
          <Link to="/terms">이용약관</Link>
          <Link to="/privacy">개인정보 처리방침</Link>
        </nav>
      </div>
    </footer>
  );
}

function AnimalBoardRouteAlias() {
  const { boardCode = "" } = useParams();
  return COMMON_BOARD_CODES.has(boardCode) ? (
    <Navigate to={`/boards/${boardCode}`} replace />
  ) : (
    <AnimalCommunityPage />
  );
}

/** The sighting form is part of the alert page; this address stays for links and the login return path. */
function SightingFormRedirect() {
  const { alertId = "" } = useParams();
  return <Navigate to={`/lost-found/${alertId}#report`} replace />;
}

function ModeratorRoute({ children }: { children: ReactNode }) {
  const navigate = useNavigate();
  const location = useLocation();
  const { status, member } = useAuth();

  useEffect(() => {
    if (status === "anonymous") navigate(`/login?next=${encodeURIComponent(location.pathname + location.search)}`, { replace: true });
    else if (status === "authenticated" && member?.role !== "MODERATOR") navigate("/", { replace: true });
  }, [location.pathname, location.search, member?.role, navigate, status]);

  if (status === "error") return <AuthError />;
  if (status !== "authenticated" || member?.role !== "MODERATOR") {
    return <PageState loading message="운영자 권한을 확인하는 중..." />;
  }
  return <>{children}</>;
}

function MemberRoute({ children }: { children: ReactNode }) {
  const navigate = useNavigate();
  const location = useLocation();
  const { status, member } = useAuth();

  useEffect(() => {
    if (status === "anonymous") navigate(`/login?next=${encodeURIComponent(location.pathname + location.search)}`, { replace: true });
    else if (status === "authenticated" && member?.role !== "MEMBER") navigate("/", { replace: true });
  }, [location.pathname, location.search, member?.role, navigate, status]);

  if (status === "error") return <AuthError />;
  if (status !== "authenticated" || member?.role !== "MEMBER") {
    return <PageState loading message="회원 권한을 확인하는 중..." />;
  }
  return <>{children}</>;
}

function NonModeratorRoute({ children }: { children: ReactNode }) {
  const navigate = useNavigate();
  const { status, member } = useAuth();

  useEffect(() => {
    if (status === "authenticated" && member?.role === "MODERATOR") navigate("/", { replace: true });
  }, [member?.role, navigate, status]);

  if (status === "error") return <AuthError />;
  if (status === "loading" || (status === "authenticated" && member?.role === "MODERATOR")) {
    return <PageState loading message="접근 권한을 확인하는 중..." />;
  }
  return <>{children}</>;
}

function AuthError() {
  const { refresh } = useAuth();
  return <PageState message="로그인 상태를 확인하지 못했습니다."><button className="button button-soft" type="button" onClick={refresh}>다시 시도</button></PageState>;
}

function NotFoundPage() {
  return <PageState title="페이지를 찾을 수 없습니다" message="주소가 잘못되었거나, 지워졌거나, 공개되지 않은 페이지입니다."><Link className="button button-primary" to="/">홈으로 돌아가기</Link></PageState>;
}

function RoutePerformanceProbe({ path, startedAt }: { path: string; startedAt: number }) {
  useEffect(() => {
    const frame = window.requestAnimationFrame(() => {
      recordRouteTiming(path, performance.now() - startedAt);
    });
    return () => window.cancelAnimationFrame(frame);
  }, [path, startedAt]);
  return null;
}

function AppShell() {
  const location = useLocation();
  const routeKey = `${location.pathname}${location.search}`;
  const routeStartRef = useRef<{ key: string; startedAt: number }>({ key: routeKey, startedAt: typeof performance === "undefined" ? 0 : performance.now() });
  if (routeStartRef.current.key !== routeKey) {
    routeStartRef.current = { key: routeKey, startedAt: typeof performance === "undefined" ? 0 : performance.now() };
  }

  useEffect(() => {
    installPerformanceObservers();
  }, []);

  useKeptScroll();
  useEffect(() => applySeo(location), [location.pathname, location.search]);

  return (
    <div className="app-shell-bg">
      <a className="skip-link" href="#main-content">본문으로 바로가기</a>
      <Header />
      <div id="main-content" tabIndex={-1}>
      <PinnedNotices />
      <Suspense fallback={<PageState loading message="화면을 준비하는 중..." />}>
        <ErrorBoundary resetKey={location.key}>
          <RoutePerformanceProbe path={routeKey} startedAt={routeStartRef.current.startedAt} />
          <Routes>
        <Route path="/" element={<HomeFeedPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/signup" element={<SignUpPage />} />
        <Route path="/password/reset" element={<PasswordResetPage />} />
        <Route path="/verify-email" element={<VerifyEmailPage />} />
        <Route path="/unsubscribe" element={<UnsubscribePage />} />
        <Route path="/admin/mfa" element={<ModeratorRoute><MfaPage /></ModeratorRoute>} />
        <Route path="/onboarding" element={<MemberRoute><OnboardingPage /></MemberRoute>} />
        <Route path="/boards" element={<Navigate to="/boards/all" replace />} />
        <Route path="/boards/:boardCode" element={<CommonBoardPage />} />
        <Route path="/animals/all/:boardCode" element={<AnimalBoardRouteAlias />} />
        <Route path="/animals/:animalCode" element={<AnimalCommunityPage />} />
        <Route path="/animals/:animalCode/:boardCode" element={<AnimalBoardRouteAlias />} />
        <Route path="/profile" element={<ProfilePage />} />
        <Route path="/notifications" element={<NotificationPage />} />
        <Route path="/privacy" element={<LegalPage />} />
        <Route path="/terms" element={<LegalPage />} />
        <Route path="/rules" element={<LegalPage />} />
        <Route path="/my-posts" element={<MemberRoute><PersonalPostsPage /></MemberRoute>} />
        <Route path="/notices" element={<NoticeListPage />} />
        <Route path="/notices/:noticeId" element={<NoticeDetailPage />} />
        <Route path="/admin/guides" element={<ModeratorRoute><AdminGuidesPage /></ModeratorRoute>} />
        <Route path="/admin/neighborhoods" element={<ModeratorRoute><AdminNeighborhoodsPage /></ModeratorRoute>} />
        <Route path="/admin/notices" element={<ModeratorRoute><AdminNoticesPage /></ModeratorRoute>} />
        <Route path="/following" element={<MemberRoute><FollowingPage /></MemberRoute>} />
        <Route path="/profile/relationships" element={<MemberRoute><RelationshipsPage /></MemberRoute>} />
        <Route path="/my-activity" element={<MemberRoute><MyActivityPage /></MemberRoute>} />
        <Route path="/saved" element={<MemberRoute><PersonalPostsPage saved /></MemberRoute>} />
        <Route path="/bookmarks" element={<MemberRoute><PersonalPostsPage saved /></MemberRoute>} />
        <Route path="/search" element={<SearchPage />} />
        <Route path="/search/guest" element={<SearchPage guest />} />
        <Route path="/corrections/new" element={<NonModeratorRoute><ContactPage correction /></NonModeratorRoute>} />
        <Route path="/contact/mine" element={<MemberRoute><MyInquiriesPage /></MemberRoute>} />
        <Route path="/contact" element={<NonModeratorRoute><ContactPage /></NonModeratorRoute>} />
        <Route path="/best" element={<BestPage />} />
        <Route path="/adoptions/new" element={<MemberRoute><AdoptionCreatePage /></MemberRoute>} />
        <Route path="/adoptions/:adoptionId/edit" element={<MemberRoute><AdoptionEditPage /></MemberRoute>} />
        <Route path="/adoptions/:adoptionId" element={<AdoptionDetailPage />} />
        <Route path="/volunteer" element={<VolunteerListPage />} />
        <Route path="/volunteer/new" element={<MemberRoute><VolunteerFormPage /></MemberRoute>} />
        <Route path="/volunteer/:opportunityId/edit" element={<MemberRoute><VolunteerEditPage /></MemberRoute>} />
        <Route path="/volunteer/:opportunityId" element={<VolunteerDetailPage />} />
        <Route path="/reviews" element={<ReviewsPage />} />
        <Route path="/hospital-reviews" element={<HospitalReviewListPage />} />
        <Route path="/hospital-reviews/new" element={<MemberRoute><HospitalReviewFormPage /></MemberRoute>} />
        <Route path="/hospital-reviews/:reviewId/edit" element={<MemberRoute><HospitalReviewEditPage /></MemberRoute>} />
        <Route path="/hospital-reviews/:reviewId" element={<HospitalReviewDetailPage />} />
        <Route path="/towns/:townSlug" element={<TownLandingPage />} />
        <Route path="/towns/:townSlug/:sectionSlug" element={<Navigate to=".." relative="path" replace />} />
        <Route path="/lounges/breeds/:breedCode" element={<BreedLoungePage />} />
        <Route path="/admin/reports" element={<ModeratorRoute><AdminReportsPage /></ModeratorRoute>} />
        <Route path="/admin/reports/:reportId" element={<ModeratorRoute><AdminReportsPage /></ModeratorRoute>} />
        <Route path="/admin/recent" element={<ModeratorRoute><AdminRecentPage /></ModeratorRoute>} />
        <Route path="/admin/comments" element={<ModeratorRoute><AdminCommentModerationPage /></ModeratorRoute>} />
        <Route path="/admin/posting-rules" element={<ModeratorRoute><AdminPostingRulesPage /></ModeratorRoute>} />
        <Route path="/admin/hidden-posts" element={<ModeratorRoute><AdminHiddenPostsPage /></ModeratorRoute>} />
        <Route path="/admin" element={<ModeratorRoute><AdminHomePage /></ModeratorRoute>} />
        <Route path="/admin/ops" element={<ModeratorRoute><AdminHomePage /></ModeratorRoute>} />
        <Route path="/admin/client-errors" element={<ModeratorRoute><AdminClientErrorsPage /></ModeratorRoute>} />
        <Route path="/admin/password" element={<ModeratorRoute><AdminPasswordPage /></ModeratorRoute>} />
        <Route path="/admin/auth-audits" element={<ModeratorRoute><AdminAuthAuditsPage /></ModeratorRoute>} />
        <Route path="/admin/breeds" element={<ModeratorRoute><AdminBreedsPage /></ModeratorRoute>} />
        <Route path="/admin/corrections" element={<ModeratorRoute><AdminCorrectionPage /></ModeratorRoute>} />
        <Route path="/admin/moderation-logs" element={<ModeratorRoute><AdminModerationLogsPage /></ModeratorRoute>} />
        <Route path="/admin/members" element={<ModeratorRoute><AdminMembersPage /></ModeratorRoute>} />
        <Route path="/admin/members/:memberId" element={<ModeratorRoute><AdminMemberPage /></ModeratorRoute>} />
        <Route path="/admin/moderation/direct" element={<Navigate to="/admin/members" replace />} />
        <Route path="/admin/personalization" element={<ModeratorRoute><AdminPersonalizationPage /></ModeratorRoute>} />
        <Route path="/admin/policies" element={<ModeratorRoute><AdminPoliciesPage /></ModeratorRoute>} />
        <Route path="/guides" element={<LocalCareListPage />} />
        <Route path="/guides/:resourceId" element={<LocalCareDetailPage />} />
        <Route path="/campaigns/neighborhood-map" element={<NeighborhoodMapPage />} />
        <Route path="/commercial" element={<MarketplaceListPage />} />
        <Route path="/lounges/breeds/:breedCode/groupbuys/new" element={<Navigate to="/marketplace/new" replace />} />
        <Route path="/gatherings" element={<GatheringListPage />} />
        <Route path="/care" element={<CareListPage />} />
        <Route path="/care/new" element={<MemberRoute><CareFormPage /></MemberRoute>} />
        <Route path="/care/:requestId/edit" element={<MemberRoute><CareEditPage /></MemberRoute>} />
        <Route path="/care/:requestId" element={<CareDetailPage />} />
        <Route path="/gatherings/new" element={<MemberRoute><GatheringFormPage /></MemberRoute>} />
        <Route path="/gatherings/:gatheringId/edit" element={<MemberRoute><GatheringEditPage /></MemberRoute>} />
        <Route path="/gatherings/:gatheringId" element={<GatheringDetailPage />} />
        <Route path="/members/:memberId" element={<PublicMemberProfilePage />} />
        <Route path="/users/:memberId" element={<PublicMemberProfilePage />} />
        <Route path="/posts/new" element={<MemberRoute><PublicationCreatePage /></MemberRoute>} />
        <Route path="/guest/posts/new" element={<NonModeratorRoute><GuestPublicationCreatePage /></NonModeratorRoute>} />
        <Route path="/posts/:publicationId/edit" element={<MemberRoute><PublicationEditPage /></MemberRoute>} />
        <Route path="/posts/:publicationId" element={<PublicationDetailPage />} />
        <Route path="/posts/:publicationId/guest" element={<PublicationDetailPage />} />
        <Route path="/marketplace" element={<MarketplaceListPage />} />
        <Route path="/marketplace/new" element={<MemberRoute><MarketplaceFormPage /></MemberRoute>} />
        <Route path="/marketplace/:listingId/edit" element={<MemberRoute><MarketplaceFormPage edit /></MemberRoute>} />
        <Route path="/marketplace/:listingId" element={<MarketplaceDetailPage />} />
        <Route path="/lost-found" element={<LostFoundListPage />} />
        <Route path="/lost-found/new" element={<MemberRoute><LostFoundAlertFormPage /></MemberRoute>} />
        <Route path="/lost/new" element={<MemberRoute><LostFoundAlertFormPage /></MemberRoute>} />
        <Route path="/lost-found/:alertId/sightings/new" element={<MemberRoute><SightingFormRedirect /></MemberRoute>} />
        <Route path="/lost-found/sightings/:sightingId/exact" element={<MemberRoute><LostFoundExactLocationPage /></MemberRoute>} />
        <Route path="/lost-found/:alertId/edit" element={<MemberRoute><LostFoundAlertEditPage /></MemberRoute>} />
        <Route path="/lost-found/:alertId" element={<LostFoundDetailPage />} />
        <Route path="/posts/:publicationId/sightings" element={<MemberRoute><PostSightingsPage /></MemberRoute>} />
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
      </ErrorBoundary>
      </Suspense>
      </div>
      <Footer />
    </div>
  );
}

export default function App() {
  return <AuthProvider><CurrentBoardProvider><AppShell /></CurrentBoardProvider></AuthProvider>;
}
