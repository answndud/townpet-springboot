import { TextArea } from "./Fields";
import { useState, type FormEvent, type ReactNode } from "react";
import { catalogAdminApi } from "../api/admin";
import { ApiError } from "../api/client";
import { useAbortableRequest } from "../hooks/useAbortableRequest";
import { useDraft } from "../hooks/useDraft";
import AdminPage, { useModeratorRedirect, useSaveFailure } from "./AdminPage";
import { Entry, ListState } from "./BoardPage";
import { BoardForm } from "./FormPage";
import { SectionHeading } from "./PostRows";

export type CatalogField = { name: string; label: string; help?: string; maxLength?: number; rows?: number; options?: ReadonlyArray<readonly [string, string]>; optional?: boolean; /** Part of an address, so it cannot be changed later. */ fixed?: boolean };
type Values = Record<string, string>;

/** One list with a form that adds an item or changes the chosen one. */
export default function AdminCatalog<T>({ title, noun, path, fields, load, idOf, valuesOf, entry }: {
  title: string; noun: string; path: string; fields: CatalogField[]; load: (signal: AbortSignal) => Promise<T[]>;
  idOf: (item: T) => string; valuesOf: (item: T) => Values; entry: (item: T) => { title: ReactNode; state?: ReactNode; body?: ReactNode };
}) {
  const { data, error, loading, retry } = useAbortableRequest<T[]>(load, []);
  // `editing` is the item being changed, or empty for a new one.
  const empty: Values = { editing: "", ...Object.fromEntries(fields.map((field) => [field.name, field.options?.[0][0] ?? ""])) };
  const [values, setValues] = useDraft<Values>(`admin-${path}`, empty);
  const { editing } = values;
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState<ReactNode>(null);
  const saveFailure = useSaveFailure();
  const [notice, setNotice] = useState<string | null>(null);
  useModeratorRedirect(error);
  const [filter, setFilter] = useState("");
  const all = data ?? [];
  const items = filter.trim() ? all.filter((item) => Object.values(valuesOf(item)).join(" ").includes(filter.trim())) : all;

  function close() { setValues(empty); }
  async function submit(event: FormEvent) {
    event.preventDefault();
    if (pending) return;
    setPending(true); setActionError(null); setNotice(null);
    const input = Object.fromEntries(fields.filter((field) => !(editing && field.fixed)).map((field) => [field.name, values[field.name].trim() || null]));
    try {
      await catalogAdminApi.save(editing ? `${path}/${encodeURIComponent(editing)}` : path, Boolean(editing), input);
      setNotice(editing ? `${noun} 정보를 고쳤습니다.` : `${noun} 항목을 추가했습니다.`);
      close(); retry();
    } catch (requestError) {
      const status = requestError instanceof ApiError ? requestError.status : 0;
      setActionError(status === 409 ? "이미 있는 주소 이름입니다." : status === 400 ? "입력한 내용을 확인해 주세요." : saveFailure(requestError, "저장하지 못했습니다. 잠시 후 다시 시도해 주세요."));
    } finally { setPending(false); }
  }

  return (
    <AdminPage title={title} error={actionError} notice={notice}>
      <section>
        <SectionHeading title={editing ? `${noun} 수정` : `${noun} 추가`} />
        <BoardForm label={noun} onSubmit={submit} submitLabel={editing ? "수정 저장" : "추가"} pendingLabel="저장 중..." pending={pending} disabled={fields.some((field) => !field.optional && !values[field.name].trim())}>
          {fields.map((field) => {
            const change = (value: string) => setValues({ ...values, [field.name]: value });
            return (
              <label key={field.name}>{field.label}
                {field.options ? <select value={values[field.name]} onChange={(event) => change(event.target.value)}>{field.options.map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select>
                  : field.rows ? <TextArea rows={field.rows} maxLength={field.maxLength} value={values[field.name]} onChange={(event) => change(event.target.value)} />
                    : <input maxLength={field.maxLength} value={values[field.name]} disabled={Boolean(editing && field.fixed)} onChange={(event) => change(event.target.value)} />}
                {field.help ? <span className="field-help">{field.help}</span> : null}
              </label>
            );
          })}
          {editing ? <button className="button button-soft" type="button" onClick={close}>수정 그만두기</button> : null}
        </BoardForm>
      </section>
      <section aria-busy={loading}>
        <SectionHeading title={`${noun} 목록`} />
        {all.length > 30 ? <div className="board-form"><label>목록에서 찾기<input type="search" value={filter} onChange={(event) => setFilter(event.target.value)} /></label></div> : null}
        <ListState loading={loading} error={error ? "목록을 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : all.length ? "찾는 항목이 없습니다." : "아직 없습니다."}>
          <ul className="entry-list side-actions" aria-label={`${noun} 목록`}>
            {items.map((item) => {
              const shown = entry(item);
              return <Entry key={idOf(item)} title={shown.title} state={shown.state} actions={<button className="button button-soft" type="button" onClick={() => { setValues({ ...valuesOf(item), editing: idOf(item) }); setNotice(null); window.scrollTo?.(0, 0); }}>수정</button>}>{shown.body}</Entry>;
            })}
          </ul>
        </ListState>
      </section>
    </AdminPage>
  );
}
