import { PasswordInput } from "./components/Fields";
import { FormEvent, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { ApiError, authApi, type OpenActivity } from "./api/client";

const ACTIVITY: Record<OpenActivity["kind"], { label: string; path: string }> = {
  MARKETPLACE_LISTING: { label: "거래", path: "/marketplace" },
  GATHERING: { label: "모임", path: "/gatherings" },
  CARE_REQUEST: { label: "돌봄", path: "/care" },
  LOST_FOUND_ALERT: { label: "찾습니다", path: "/lost-found" },
};

function failureMessage(error: unknown) {
  if (error instanceof ApiError) {
    if (error.problem.code === "PASSWORD_MISMATCH") return "비밀번호가 맞지 않습니다.";
    if (error.problem.code === "ACCOUNT_PROTECTED") return "예시용 계정은 탈퇴할 수 없습니다.";
    if (error.status === 429) return "시도가 많습니다. 잠시 후 다시 시도해 주세요.";
  }
  return "탈퇴하지 못했습니다. 잠시 후 다시 시도해 주세요.";
}

export default function AccountDeletion() {
  const navigate = useNavigate();
  const [activities, setActivities] = useState<OpenActivity[] | null>(null);
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function check() {
    setBusy(true);
    setError(null);
    try {
      setActivities((await authApi.accountDeletionBlockers()).openActivities);
    } catch {
      setError("진행 중인 일을 확인하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setBusy(false);
    }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await authApi.deleteAccount(password);
      navigate("/login", { state: { accountDeleted: true } });
    } catch (requestError) {
      setBusy(false);
      // Something was opened after the check, so show what it was.
      if (requestError instanceof ApiError && requestError.problem.code === "OPEN_ACTIVITIES") return void check();
      setError(failureMessage(requestError));
    }
  }

  const failure = error ? <p className="form-error" role="alert">{error}</p> : null;
  if (!activities) {
    return (
      <div className="check-form">
        <p>탈퇴하면 계정과 프로필이 바로 지워지고 되돌릴 수 없습니다.</p>
        {failure}
        <button className="button button-soft" type="button" disabled={busy} onClick={() => void check()}>{busy ? "확인 중..." : "탈퇴 진행"}</button>
      </div>
    );
  }
  if (activities.length) {
    return (
      <>
        <p className="section-note" role="status">먼저 끝내야 할 일이 {activities.length}개 있습니다. 취소하거나 마감하거나 지운 뒤 다시 확인해 주세요.</p>
        <nav className="link-rows" aria-label="먼저 끝내야 할 일">
          {activities.map((item) => <Link key={item.id} to={`${ACTIVITY[item.kind].path}/${item.id}`}>{ACTIVITY[item.kind].label}: {item.title}</Link>)}
        </nav>
        {failure}
        <div className="post-actions post-actions-start">
          <button className="button button-soft" type="button" disabled={busy} onClick={() => void check()}>{busy ? "확인 중..." : "다시 확인"}</button>
        </div>
      </>
    );
  }
  return (
    <form className="board-form" onSubmit={submit}>
      <ul className="deletion-notes">
        <li>이메일, 비밀번호, 닉네임, 소개, 반려동물, 알림, 저장한 글, 팔로우가 지워집니다.</li>
        <li>작성한 글과 댓글은 남고, 글쓴이는 ‘탈퇴한 회원’으로 바뀝니다. 지우고 싶은 글은 <Link to="/my-posts">내가 쓴 글</Link>과 <Link to="/my-activity">거래·모임 등</Link>에서 먼저 지워 주세요.</li>
        <li>올린 입양·봉사 글은 마감되고, 봉사 신청과 돌봄 지원은 취소됩니다.</li>
      </ul>
      <PasswordInput label="비밀번호 확인" required autoComplete="current-password" maxLength={72} value={password} onChange={(event) => setPassword(event.target.value)} />
      {failure}
      <div className="post-actions post-actions-start">
        <button className="button button-danger" type="submit" disabled={busy || !password}>{busy ? "탈퇴 중..." : "탈퇴하기"}</button>
        <button className="button button-soft" type="button" disabled={busy} onClick={() => { setActivities(null); setPassword(""); setError(null); }}>취소</button>
      </div>
    </form>
  );
}
