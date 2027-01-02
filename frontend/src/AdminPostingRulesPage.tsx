import { useState, type FormEvent, type ReactNode } from "react";
import { apiFetch, apiMutate, type PostingSwitches } from "./api/client";
import AdminPage, { targetLabel, useModeratorRedirect, useSaveFailure } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { SectionHeading } from "./components/PostRows";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type PostingRules = { switches: PostingSwitches; words: string[] };
type Switch = { key: keyof PostingSwitches; name: string; label: string; warning?: string };

const PATH = "/api/admin/posting-rules";
const send = (method: string, path: string, body?: object) => apiMutate<PostingRules>(PATH + path, { method, ...(body ? { headers: { "content-type": "application/json" }, body: JSON.stringify(body) } : {}) });

const MEMBERS: Switch[] = [
  { key: "signUp", name: "SIGN_UP", label: "회원가입 허용", warning: "회원가입을 멈출까요? 다시 켤 때까지 아무도 새로 가입할 수 없습니다." },
  { key: "memberWriting", name: "MEMBER_WRITING", label: "회원 글쓰기 허용", warning: "회원 글쓰기를 멈출까요? 다시 켤 때까지 모든 회원이 글, 댓글, 신청, 사진을 올리거나 고칠 수 없습니다." },
];
const GUESTS: Switch[] = [
  { key: "posts", name: "GUEST_POSTS", label: "비회원 글쓰기 허용" },
  { key: "comments", name: "GUEST_COMMENTS", label: "비회원 댓글 허용" },
];

export default function AdminPostingRulesPage() {
  const { data, error, loading, retry } = useAbortableRequest<PostingRules>((signal) => apiFetch(PATH, { signal }), []);
  const [changed, setChanged] = useState<PostingRules | null>(null);
  const [word, setWord] = useState("");
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState<ReactNode>(null);
  const saveFailure = useSaveFailure();
  useModeratorRedirect(error);
  const rules = changed ?? data;

  async function save(change: () => Promise<PostingRules>) {
    if (pending) return false;
    setPending(true); setActionError(null);
    try { setChanged(await change()); return true; }
    catch (requestError) { setActionError(saveFailure(requestError, "저장하지 못했습니다. 잠시 후 다시 시도해 주세요.")); return false; }
    finally { setPending(false); }
  }

  async function add(event: FormEvent) {
    event.preventDefault();
    if (await save(() => send("POST", "/words", { word: word.trim() }))) setWord("");
  }

  const switches = (list: Switch[], current: PostingSwitches) => list.map(({ key, name, label, warning }) => (
    <label className="check-line switch" key={key}>
      <input type="checkbox" checked={current[key]} disabled={pending} onChange={() => { if (!current[key] || !warning || window.confirm(warning)) void save(() => send("PUT", `/switches/${name}`, { on: !current[key] })); }} />{label}
    </label>
  ));

  return (
    <AdminPage title="글쓰기 제한" error={actionError}>
      <ListState loading={loading} loadingText="설정을 불러오는 중..." error={error ? "설정을 불러오지 못했습니다." : null} onRetry={retry}>
        {rules ? <>
          <section>
            <SectionHeading title="회원" />
            <p className="section-note">도배나 공격이 이어질 때 잠시 끕니다. 이용자에게는 문제를 확인하는 동안 멈췄다고 보입니다. 비회원 쓰기는 아래에서 따로 꺼야 합니다.</p>
            {switches(MEMBERS, rules.switches)}
          </section>
          <section>
            <SectionHeading title="비회원 쓰기" />
            {switches(GUESTS, rules.switches)}
          </section>
          <GuestBlocks />
          <section>
            <SectionHeading title="금칙어" />
            <p className="section-note">이 단어가 들어간 글, 댓글, 신청은 등록되지 않습니다. 띄어쓰기나 기호를 끼워 넣어도 걸러집니다. 짧은 단어는 멀쩡한 글까지 막을 수 있습니다.</p>
            <form className="inline-form" onSubmit={add}>
              <input aria-label="금칙어" maxLength={40} value={word} onChange={(event) => setWord(event.target.value)} />
              <button className="button button-primary" type="submit" disabled={pending || word.trim().length < 2}>추가</button>
            </form>
            {rules.words.length ? <ul className="entry-list compact-rows side-actions" aria-label="금칙어 목록">{rules.words.map((item) => <Entry key={item} title={item} actions={<button className="button button-soft" type="button" disabled={pending} onClick={() => void save(() => send("DELETE", `/words?word=${encodeURIComponent(item)}`))}>지우기</button>} />)}</ul> : <p className="section-note">등록한 금칙어가 없습니다.</p>}
          </section>
        </> : null}
      </ListState>
    </AdminPage>
  );
}

type GuestBlock = { id: string; kind: string; contentId: string; title: string | null; createdAt: string; expiresAt: string };

/** Blocks are made next to what the guest wrote, and undone here. */
function GuestBlocks() {
  const { data, error, loading, retry } = useAbortableRequest<GuestBlock[]>((signal) => apiFetch("/api/admin/guest-blocks", { signal }), []);
  const [pending, setPending] = useState(false);
  const [failed, setFailed] = useState(false);

  async function unblock(id: string) {
    if (pending) return;
    setPending(true); setFailed(false);
    try { await apiMutate<void>(`/api/admin/guest-blocks/${encodeURIComponent(id)}`, { method: "DELETE" }); retry(); }
    catch { setFailed(true); }
    finally { setPending(false); }
  }

  return (
    <section>
      <SectionHeading title="막은 비회원" />
      <p className="section-note">새 글·댓글, 댓글 관리, 숨긴 글, 신고 상세에서 비회원을 막으면 여기에 나옵니다. 7일이 지나면 저절로 풀립니다.</p>
      {failed ? <p className="form-error" role="alert">풀지 못했습니다. 잠시 후 다시 시도해 주세요.</p> : null}
      <ListState loading={loading} error={error ? "막은 비회원을 불러오지 못했습니다." : null} onRetry={retry} empty={data?.length ? null : "막은 비회원이 없습니다."}>
        <ul className="entry-list compact-rows side-actions" aria-label="막은 비회원 목록">
          {(data ?? []).map((item) => <Entry key={item.id} title={item.title ?? "지워진 글"} meta={<><span>{targetLabel(item.kind)}</span><span>풀리는 시각 <time dateTime={item.expiresAt}>{formatDateTime(item.expiresAt)}</time></span></>} actions={<button className="button button-soft" type="button" disabled={pending} onClick={() => void unblock(item.id)}>풀기</button>} />)}
        </ul>
      </ListState>
    </section>
  );
}
