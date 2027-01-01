import { useState, type FormEvent } from "react";
import { contactPartnerApi, type ContactPartnerKind } from "../api/client";
import { postingError } from "../utils/postingError";
import ContactMemoBox from "./ContactMemoBox";

/** Lets the author pick one of the members who commented, and shows those two their contact note. */
export default function ContactPartnerBox({ kind, id, owner }: { kind: ContactPartnerKind; id: string; owner: boolean }) {
  const [round, setRound] = useState(0);
  const [candidates, setCandidates] = useState<Array<{ id: string; nickname: string }> | null>(null);
  const [chosen, setChosen] = useState("");
  const [pending, setPending] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);

  async function run(work: () => Promise<void>, message: string) {
    if (pending) return;
    setPending(true); setFailure(null);
    try { await work(); }
    catch (requestError) { setFailure(postingError(requestError, message)); }
    finally { setPending(false); }
  }
  const look = () => run(async () => { setChosen(""); setCandidates(await contactPartnerApi.candidates(kind, id)); }, "댓글을 쓴 회원을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.");
  const choose = (event: FormEvent) => {
    event.preventDefault();
    void run(async () => { await contactPartnerApi.choose(kind, id, chosen); setCandidates(null); setRound(round + 1); }, "연락할 회원을 정하지 못했습니다. 새로고침한 뒤 다시 시도해 주세요.");
  };
  const leave = () => {
    if (!window.confirm("연락을 끝낼까요? 상대에게 알림이 가고, 연락 메모는 둘 다 볼 수 없게 됩니다.")) return;
    void run(async () => { await contactPartnerApi.leave(kind, id); setRound(round + 1); }, "연락을 끝내지 못했습니다. 새로고침한 뒤 다시 시도해 주세요.");
  };

  const picker = candidates?.length ? (
    <form className="form-box inline-form" aria-label="연락할 회원 정하기" onSubmit={choose}>
      <label>연락할 회원<select required value={chosen} onChange={(event) => setChosen(event.target.value)}><option value="">고르기</option>{candidates.map((item) => <option key={item.id} value={item.id}>{item.nickname}</option>)}</select></label>
      <p className="field-help">댓글을 쓴 회원 중에서 고릅니다. 고른 회원에게 알림이 가고, 둘만 보는 연락 메모가 생깁니다.</p>
      <div className="form-buttons"><button className="button button-soft" type="button" onClick={() => setCandidates(null)}>취소</button><button className="button button-primary" type="submit" disabled={pending || !chosen}>{pending ? "정하는 중..." : "정하기"}</button></div>
    </form>
  ) : (
    <div className="post-actions post-actions-start">
      <button className="button button-soft" type="button" disabled={pending} onClick={() => void look()}>연락할 회원 정하기</button>
      <span className="field-help">{candidates ? "아직 댓글을 쓴 회원이 없습니다. 댓글이 달리면 정할 수 있습니다." : "전화번호를 댓글에 쓰지 않고 둘만 보는 메모로 주고받습니다."}</span>
    </div>
  );
  return (
    <>
      <ContactMemoBox key={round} kind={kind} agreementId={id} missing={owner ? picker : undefined}>
        <button className="button button-soft" type="button" disabled={pending} onClick={leave}>연락 끝내기</button>
      </ContactMemoBox>
      {failure ? <p className="form-error" role="alert">{failure}</p> : null}
    </>
  );
}
