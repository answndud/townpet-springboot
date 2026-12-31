import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import AccountDeletion from "./AccountDeletion";
import { authApi, memberApi } from "./api/client";
import { useAuth } from "./auth/AuthContext";
import PageState from "./components/PageState";
import NotificationEmailForm from "./NotificationEmailForm";
import NicknameForm from "./NicknameForm";
import PasswordForm from "./PasswordForm";
import PetList from "./components/PetList";
import { SectionHeading } from "./components/PostRows";

export default function ProfilePage() {
  const navigate = useNavigate();
  const { member, status: authStatus, updateMember } = useAuth();
  const [error, setError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [loggingOut, setLoggingOut] = useState(false);
  const [savingVisibility, setSavingVisibility] = useState(false);
  const [visibilitySaved, setVisibilitySaved] = useState(false);
  const [showPublicPosts, setShowPublicPosts] = useState(true);
  const [showPublicComments, setShowPublicComments] = useState(true);
  const [showPublicPets, setShowPublicPets] = useState(true);
  const [showPublicReactions, setShowPublicReactions] = useState(true);

  useEffect(() => {
    if (authStatus === "anonymous") { navigate("/login?next=/profile", { replace: true }); return; }
    if (authStatus === "error") { setError("로그인 상태를 확인하지 못했습니다."); return; }
    if (!member) return;
    setShowPublicPosts(member.showPublicPosts);
    setShowPublicComments(member.showPublicComments);
    setShowPublicPets(member.showPublicPets);
    setShowPublicReactions(member.showPublicReactions);
  }, [member, authStatus, navigate]);

  async function logout() {
    setLoggingOut(true);
    setActionError(null);
    try {
      await authApi.logout();
      navigate("/login");
    } catch {
      setActionError("로그아웃하지 못했습니다. 잠시 후 다시 시도해 주세요.");
      setLoggingOut(false);
    }
  }

  async function saveVisibility(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!member) return;
    setSavingVisibility(true);
    setVisibilitySaved(false);
    setActionError(null);
    try {
      const updated = await memberApi.updateProfile({
        showPublicPosts,
        showPublicComments,
        showPublicPets,
        showPublicReactions,
      });
      updateMember(updated);
      setVisibilitySaved(true);
    } catch {
      setActionError("공개 범위를 저장하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setSavingVisibility(false);
    }
  }

  if (error) return <PageState message={error}><button className="button button-primary" type="button" onClick={() => navigate("/login")}>로그인으로</button></PageState>;
  if (!member) return <PageState loading message="프로필을 불러오는 중..." />;

  const isMember = member.role === "MEMBER";
  return (
    <main className="page form-page">
      <header className="form-heading"><h1>{member.nickname}님의 프로필</h1>{isMember ? null : <p>운영자 계정입니다.</p>}</header>
      {actionError ? <p className="form-error" role="alert">{actionError}</p> : null}
      {isMember ? (
        <>
          <nav className="link-rows" aria-label="내 활동">
            <Link to="/my-posts">내 작성글</Link>
            <Link to={`/members/${member.id}?tab=comments`}>내가 쓴 댓글</Link>
            <Link to="/saved">저장한 글</Link>
            <Link to="/following">팔로우한 회원 글</Link>
            <Link to="/profile/relationships">팔로우·차단한 회원</Link>
            <Link to="/notifications">알림</Link>
            <Link to="/contact/mine">내 문의</Link>
            <Link to="/onboarding">내 동네 설정</Link>
          </nav>
          <section>
            <SectionHeading title="소개" href="/onboarding" more="고치기" />
            <p className="section-note">{member.bio || "아직 소개가 없습니다."}</p>
          </section>
          <section>
            <SectionHeading title="닉네임" />
            <NicknameForm member={member} />
          </section>
          <section>
            <SectionHeading title="반려동물" href="/onboarding" more="고치기" />
            <PetList pets={member.pets} />
          </section>
          <section>
            <SectionHeading title="공개 범위" />
            <form className="check-form" onSubmit={saveVisibility}>
              <p>끄면 다른 회원이 내 프로필에서 볼 수 없습니다.</p>
              <label><input type="checkbox" checked={showPublicPosts} onChange={(event) => setShowPublicPosts(event.target.checked)} /> 게시글 공개</label>
              <label><input type="checkbox" checked={showPublicComments} onChange={(event) => setShowPublicComments(event.target.checked)} /> 댓글 활동 공개</label>
              <label><input type="checkbox" checked={showPublicPets} onChange={(event) => setShowPublicPets(event.target.checked)} /> 반려동물 공개</label>
              <label><input type="checkbox" checked={showPublicReactions} onChange={(event) => setShowPublicReactions(event.target.checked)} /> 추천 활동 공개</label>
              {visibilitySaved ? <p className="action-notice start" role="status">공개 범위가 저장되었습니다.</p> : null}
              <button className="button button-primary" type="submit" disabled={savingVisibility}>{savingVisibility ? "저장 중..." : "공개 범위 저장"}</button>
            </form>
          </section>
        </>
      ) : null}
      <div className="post-actions post-actions-start">
        {isMember ? null : <Link className="button button-primary" to="/admin">운영 콘솔</Link>}
        <button className="button button-soft" type="button" onClick={logout} disabled={loggingOut}>{loggingOut ? "로그아웃 중..." : "로그아웃"}</button>
      </div>
      {isMember ? <section><SectionHeading title="메일 알림" /><NotificationEmailForm /></section> : null}
      {isMember ? <section><SectionHeading title="비밀번호" /><PasswordForm /></section> : null}
      {isMember ? <section><SectionHeading title="회원 탈퇴" /><AccountDeletion /></section> : null}
    </main>
  );
}
