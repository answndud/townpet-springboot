import { useState, type FormEvent, type ReactNode } from "react";
import { apiFetch, apiMutate } from "./api/client";
import AdminPage, { useModeratorRedirect, useSaveFailure } from "./components/AdminPage";
import { DataRows, ListState } from "./components/BoardPage";
import { SectionHeading } from "./components/PostRows";
import { animalLabel } from "./features/community/boards";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type Candidate = { publicationId: string; title: string; createdAt: string };
type Thresholds = { items: { board: string; minLikes: number }[] };

const PATH = "/api/admin/popular-thresholds";
const MAX = 1000;
const valid = (value: string) => /^\d+$/.test(value) && Number(value) >= 1 && Number(value) <= MAX;

/** How many likes put a post on each board's popular list, and what the front page's list holds now. */
export default function AdminPersonalizationPage() {
  const popular = useAbortableRequest<{ candidates: Candidate[] }>((signal) => apiFetch("/api/admin/personalization", { signal }), []);
  const { data, error, loading, retry } = useAbortableRequest<Thresholds>((signal) => apiFetch(PATH, { signal }), []);
  const [saved, setSaved] = useState<Thresholds | null>(null);
  const [edits, setEdits] = useState<Record<string, string>>({});
  const [pending, setPending] = useState(false);
  const [actionError, setActionError] = useState<ReactNode>(null);
  const saveFailure = useSaveFailure();
  const [notice, setNotice] = useState<string | null>(null);
  useModeratorRedirect(error ?? popular.error);
  const thresholds = (saved ?? data)?.items ?? [];
  const changes = thresholds.filter(({ board, minLikes }) => edits[board] !== undefined && edits[board] !== String(minLikes)).map(({ board }) => [board, edits[board]] as const);
  const wrong = changes.some(([, value]) => !valid(value));
  const candidates = popular.data?.candidates ?? [];

  async function save(event: FormEvent) {
    event.preventDefault();
    if (pending || wrong || !changes.length) return;
    setPending(true); setActionError(null); setNotice(null);
    try {
      const minLikes = Object.fromEntries(changes.map(([board, value]) => [board, Number(value)]));
      setSaved(await apiMutate<Thresholds>(PATH, { method: "PATCH", headers: { "content-type": "application/json" }, body: JSON.stringify({ minLikes }) }));
      setEdits({});
      setNotice("인기글 기준을 저장했습니다.");
      popular.retry();
    } catch (requestError) { setActionError(saveFailure(requestError, "저장하지 못했습니다. 잠시 후 다시 시도해 주세요.")); }
    finally { setPending(false); }
  }

  return (
    <AdminPage title="인기글 설정" error={actionError} notice={notice}>
      <section>
        <SectionHeading title="게시판별 기준" />
        <p className="section-note">추천을 이만큼 받은 글이 그 게시판의 인기글에 나옵니다. ‘전체’는 홈의 인기글과 전체 동물 게시판에 쓰입니다.</p>
        <ListState loading={loading} loadingText="기준을 불러오는 중..." error={error ? "기준을 불러오지 못했습니다." : null} onRetry={retry}>
          <form className="inline-form" onSubmit={save} noValidate>
            <div className="threshold-fields">
              {thresholds.map(({ board, minLikes }) => {
                const value = edits[board] ?? String(minLikes);
                return <label key={board}>{board === "ALL" ? "전체" : animalLabel(board)}<input type="number" inputMode="numeric" min={1} max={MAX} value={value} aria-invalid={!valid(value) || undefined} disabled={pending} onChange={(event) => { setNotice(null); setEdits({ ...edits, [board]: event.target.value }); }} /></label>;
              })}
            </div>
            {wrong ? <p className="form-error" role="alert">1부터 {MAX.toLocaleString()} 사이의 숫자를 적어 주세요.</p> : null}
            <div><button className="button button-primary" type="submit" disabled={pending || wrong || !changes.length}>{pending ? "저장 중..." : "저장"}</button></div>
          </form>
        </ListState>
      </section>
      <section aria-busy={popular.loading}>
        <SectionHeading title="지금 홈에 나오는 인기글" />
        <ListState loading={popular.loading} loadingText="인기글을 불러오는 중..." error={popular.error ? "인기글을 불러오지 못했습니다." : null} onRetry={popular.retry} empty={candidates.length ? null : "기준을 넘은 글이 없습니다."}>
          <DataRows label="홈 인기글" columns={[{ label: "작성", width: "170px" }]}
            rows={candidates.map((item) => ({ key: item.publicationId, href: `/posts/${item.publicationId}`, title: item.title, cells: [<time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time>] }))} />
        </ListState>
      </section>
    </AdminPage>
  );
}
