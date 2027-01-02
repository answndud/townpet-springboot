import { TextArea } from "./Fields";
import { useState, type FormEvent, type ReactNode } from "react";
import { ApiError, contactMemoApi, type ContactMemo, type ContactMemoKind } from "../api/client";
import { useAbortableRequest } from "../hooks/useAbortableRequest";
import { formatDateTimeLong } from "../utils/date";
import { postingError } from "../utils/postingError";

/** Shows nothing to anyone but the two members, unless `missing` says what to tell them. */
export default function ContactMemoBox({ kind, agreementId, missing, children }: { kind: ContactMemoKind; agreementId: string; missing?: ReactNode; children?: ReactNode }) {
  const { data, error, retry } = useAbortableRequest<ContactMemo>((signal) => contactMemoApi.read(kind, agreementId, signal), [kind, agreementId]);
  const [saved, setSaved] = useState<ContactMemo | null>(null);
  const [draft, setDraft] = useState<string | null>(null);
  const [pending, setPending] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const memo = saved ?? data;

  if (error && error instanceof ApiError && error.status === 404) return typeof missing === "string" ? <p className="field-help">{missing}</p> : <>{missing}</>;
  if (error) return <p className="form-error" role="alert">연락 메모를 불러오지 못했습니다. <button className="button button-soft" type="button" onClick={retry}>다시 시도</button></p>;
  if (!memo) return null;

  async function save(event: FormEvent) {
    event.preventDefault();
    if (!memo || draft === null || pending) return;
    setPending(true); setFailure(null);
    try {
      setSaved(await contactMemoApi.write(kind, agreementId, draft.trim(), memo.version));
      setDraft(null);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 409) {
        // What was typed stays, above it what the other member wrote in the meantime.
        const latest = await contactMemoApi.read(kind, agreementId).catch(() => null);
        if (latest) setSaved(latest);
        setFailure("그사이 상대가 메모를 고쳤습니다. 바뀐 메모를 확인하고 다시 저장해 주세요.");
      } else if (requestError instanceof ApiError && requestError.status === 404) setFailure("약속이 끝났거나 취소되어 메모를 저장할 수 없습니다.");
      else setFailure(postingError(requestError, "메모를 저장하지 못했습니다. 잠시 후 다시 시도해 주세요."));
    } finally { setPending(false); }
  }

  const written = memo.body && memo.updatedAt;
  return (
    <section className="form-box contact-memo" aria-label="연락 메모">
      <h2>연락 메모</h2>
      <p className="field-help">{memo.partnerNickname}님과 둘만 볼 수 있습니다. 연락처나 만날 곳을 적어 두세요. 약속이 끝나면 지워집니다.</p>
      {written ? <><p className="entry-body">{memo.body}</p><p className="field-help">{memo.writtenByMe ? "내가" : `${memo.partnerNickname}님이`} 고침 <time dateTime={memo.updatedAt!}>{formatDateTimeLong(memo.updatedAt!)}</time></p></> : null}
      {failure ? <p className="form-error" role="alert">{failure}</p> : null}
      {draft === null ? (
        <div className="entry-actions"><button className="button button-soft" type="button" onClick={() => setDraft(memo.body)}>{written ? "메모 고치기" : "메모 쓰기"}</button>{children}</div>
      ) : (
        <form className="inline-form" aria-label="연락 메모 쓰기" onSubmit={save}>
          <TextArea aria-label="메모" rows={3} maxLength={1000} autoFocus value={draft} onChange={(event) => setDraft(event.target.value)} />
          <div className="form-buttons"><button className="button button-soft" type="button" onClick={() => { setDraft(null); setFailure(null); }}>취소</button><button className="button button-primary" type="submit" disabled={pending}>{pending ? "저장 중..." : "메모 저장"}</button></div>
        </form>
      )}
    </section>
  );
}
