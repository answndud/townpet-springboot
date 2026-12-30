import { useState, type FormEvent } from "react";
import { postingRulesApi, type GuestWriting, type PostingRules } from "./api/client";
import AdminPage, { useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { SectionHeading } from "./components/PostRows";
import { useAbortableRequest } from "./hooks/useAbortableRequest";

export default function AdminPostingRulesPage() {
  const { data, error, loading, retry } = useAbortableRequest<PostingRules>((signal) => postingRulesApi.get(signal), []);
  const [changed, setChanged] = useState<PostingRules | null>(null);
  const [word, setWord] = useState("");
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  useModeratorRedirect(error);
  const rules = changed ?? data;

  async function save(change: () => Promise<PostingRules>) {
    if (pending) return false;
    setPending(true); setActionError(null);
    try { setChanged(await change()); return true; }
    catch { setActionError("저장하지 못했습니다. 잠시 후 다시 시도해 주세요."); return false; }
    finally { setPending(false); }
  }

  async function add(event: FormEvent) {
    event.preventDefault();
    if (await save(() => postingRulesApi.addWord(word.trim()))) setWord("");
  }

  const toggle = (key: keyof GuestWriting) => { if (rules) void save(() => postingRulesApi.setGuests({ ...rules.guests, [key]: !rules.guests[key] })); };

  return (
    <AdminPage title="글쓰기 제한" error={actionError}>
      <ListState loading={loading} loadingText="설정을 불러오는 중..." error={error ? "설정을 불러오지 못했습니다." : null} onRetry={retry}>
        {rules ? <>
          <section>
            <SectionHeading title="비회원 쓰기" />
            <label className="check-line"><input type="checkbox" checked={rules.guests.posts} disabled={pending} onChange={() => toggle("posts")} />비회원 글쓰기 허용</label>
            <label className="check-line"><input type="checkbox" checked={rules.guests.comments} disabled={pending} onChange={() => toggle("comments")} />비회원 댓글 허용</label>
          </section>
          <section>
            <SectionHeading title="금칙어" />
            <p className="section-note">이 단어가 들어간 글, 댓글, 신청은 등록되지 않습니다. 띄어쓰기나 기호를 끼워 넣어도 걸러집니다. 짧은 단어는 멀쩡한 글까지 막을 수 있습니다.</p>
            <form className="inline-form" onSubmit={add}>
              <input aria-label="금칙어" maxLength={40} value={word} onChange={(event) => setWord(event.target.value)} />
              <button className="button button-primary" type="submit" disabled={pending || word.trim().length < 2}>추가</button>
            </form>
            {rules.words.length ? <ul className="entry-list" aria-label="금칙어 목록">{rules.words.map((item) => <Entry key={item} title={item} actions={<button className="button button-soft" type="button" disabled={pending} onClick={() => void save(() => postingRulesApi.removeWord(item))}>지우기</button>} />)}</ul> : <p className="section-note">등록한 금칙어가 없습니다.</p>}
          </section>
        </> : null}
      </ListState>
    </AdminPage>
  );
}
