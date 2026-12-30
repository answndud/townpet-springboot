import { useState, type FormEvent } from "react";
import { noticeApi, type Notice, type NoticeInput } from "./api/client";
import AdminPage, { useModeratorRedirect } from "./components/AdminPage";
import { Entry, ListState } from "./components/BoardPage";
import { BoardForm } from "./components/FormPage";
import { SectionHeading } from "./components/PostRows";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

const EMPTY: NoticeInput = { title: "", body: "", pinned: true, published: true };

export default function AdminNoticesPage() {
  const { data, error, loading, retry } = useAbortableRequest<Notice[]>((signal) => noticeApi.all(signal), []);
  const [changed, setChanged] = useState<Notice[] | null>(null);
  const [editing, setEditing] = useState<string | null>(null);
  const [form, setForm] = useState<NoticeInput>(EMPTY);
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  useModeratorRedirect(error);
  const items = changed ?? data ?? [];

  async function save(change: () => Promise<Notice[]>, done: string) {
    if (pending) return false;
    setPending(true); setActionError(null); setNotice(null);
    try { setChanged(await change()); setNotice(done); return true; }
    catch { setActionError("공지를 저장하지 못했습니다. 잠시 후 다시 시도해 주세요."); return false; }
    finally { setPending(false); }
  }
  function close() { setEditing(null); setForm(EMPTY); }
  async function submit(event: FormEvent) {
    event.preventDefault();
    if (await save(() => editing ? noticeApi.update(editing, form) : noticeApi.create(form), editing ? "공지를 고쳤습니다." : "공지를 올렸습니다.")) close();
  }
  function edit({ id, title, body, pinned, published }: Notice) {
    setEditing(id); setForm({ title, body, pinned, published }); setNotice(null);
    window.scrollTo?.(0, 0);
  }

  return (
    <AdminPage title="공지" error={actionError} notice={notice}>
      <section>
        <SectionHeading title={editing ? "공지 수정" : "공지 쓰기"} />
        <BoardForm label="공지" onSubmit={submit} submitLabel={editing ? "수정 저장" : "올리기"} pendingLabel="저장 중..." pending={pending} disabled={!form.title.trim() || !form.body.trim()}>
          <label>제목<input maxLength={120} value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} /></label>
          <label>내용<textarea rows={8} maxLength={10000} value={form.body} onChange={(event) => setForm({ ...form, body: event.target.value })} /></label>
          <label className="check-line"><input type="checkbox" checked={form.pinned} onChange={(event) => setForm({ ...form, pinned: event.target.checked })} />첫 화면과 게시판 위에 고정 (최근 3개까지 보입니다)</label>
          {editing ? <button className="button button-soft" type="button" onClick={close}>수정 그만두기</button> : null}
        </BoardForm>
      </section>
      <section className="ruled-list" aria-busy={loading}>
        <SectionHeading title="올린 공지" />
        <ListState loading={loading} loadingText="공지를 불러오는 중..." error={error ? "공지를 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "아직 올린 공지가 없습니다."}>
          <ul className="entry-list" aria-label="공지 목록">
            {items.map((item) => (
              <Entry key={item.id} title={item.title} meta={<time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>}
                state={<strong className={item.published ? "state-label" : "state-label ended"}>{item.published ? item.pinned ? "고정" : "공개" : "내림"}</strong>}
                actions={<>
                  <button className="button button-soft" type="button" disabled={pending} onClick={() => edit(item)}>수정</button>
                  <button className="button button-soft" type="button" disabled={pending} onClick={() => void save(() => noticeApi.update(item.id, { title: item.title, body: item.body, pinned: item.pinned, published: !item.published }), item.published ? "공지를 내렸습니다." : "공지를 다시 올렸습니다.")}>{item.published ? "내리기" : "다시 올리기"}</button>
                </>}>{item.body}</Entry>
            ))}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
