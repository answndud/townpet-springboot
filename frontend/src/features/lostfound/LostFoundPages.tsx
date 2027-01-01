import { FormEvent, useState } from "react";
import { Link, useLocation, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { ApiError, lostFoundApi, type LostAnimalKind, type LostFoundAlert, type LostFoundAlertKind } from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import BoardPage, { BoardHeading, DataRows, ListState, ListTabs } from "../../components/BoardPage";
import BoardSearch from "../../components/BoardSearch";
import { BoardForm, MemberFormPage } from "../../components/FormPage";
import PhotoField, { PhotoError, usePhotos } from "../../components/PhotoField";
import PageState from "../../components/PageState";
import WriteLink from "../../components/WriteLink";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { useLoadMore } from "../../hooks/useLoadMore";
import { formatListTime, toDateTimeLocalValue } from "../../utils/date";
import { ANIMAL_KINDS, AlertState, animalKindLabel } from "./LostFoundRows";
import NeighborhoodSelect from "../neighborhood/NeighborhoodSelect";
import { townOf } from "../neighborhood/MyNeighborhoodFilter";
import { useNeighborhoods } from "../neighborhood/NeighborhoodField";
import PlaceSelect, { EMPTY_PLACE, placeInput } from "./PlaceSelect";
import { placeName } from "./regions";
import { editingError, postingError } from "../../utils/postingError";
import { draftName, useDraft } from "../../hooks/useDraft";

const KIND_TABS = [["", "전체"], ["LOST", "찾는 중"], ["FOUND", "보호 중"]] as const;

const RADII = ["5000", "10000", "20000", "50000"];
const DEFAULT_RADIUS = "10000";
/** In the address of a member who asked for every neighborhood, where nothing means their own. */
const EVERYWHERE = "all";

type Filter = { neighborhoodId: string; radius: string; animal: LostAnimalKind | "" };

export function LostFoundListPage() {
  const { member, status } = useAuth();
  const [params, setParams] = useSearchParams();
  const own = member?.role === "MEMBER" ? member.neighborhoodId ?? "" : "";
  const neighborhoodId = townOf(params) || (params.get("town") === EVERYWHERE ? "" : own);
  // Whose neighborhood it is must be known before the first search, unless the address names one.
  const waiting = status === "loading" && !params.get("town");
  const radius = RADII.find((value) => value === params.get("radius")) ?? DEFAULT_RADIUS;
  const animal = ANIMAL_KINDS.find(([code]) => code === params.get("animal"))?.[0] ?? "";
  const kind = KIND_TABS.find(([code]) => code === params.get("kind"))?.[0] ?? "";
  const query = params.get("q") ?? "";
  function change(values: Record<string, string>) {
    const next = new URLSearchParams(params);
    for (const [name, value] of Object.entries(values)) if (value) next.set(name, value); else next.delete(name);
    setParams(next);
  }
  const { items: alerts, error: requestError, loading, retry, more } = useLoadMore<LostFoundAlert>((cursor, signal) => waiting ? new Promise(() => undefined) :
    lostFoundApi.list({ kind: kind || undefined, animalKind: animal || undefined, q: query, neighborhoodId: neighborhoodId || undefined, radiusMeters: neighborhoodId ? Number(radius) : undefined, limit: 30, cursor }, signal),
  [waiting, kind, neighborhoodId, radius, animal, query]);

  return (
    <BoardPage>
      <BoardHeading title="찾습니다" note="잃어버린 동물과 보호 중인 동물을 알리는 게시판입니다.">
        <WriteLink to="/lost-found/new">글 올리기</WriteLink>
      </BoardHeading>
      <PlaceFilter key={`${neighborhoodId}|${radius}|${animal}`} applied={{ neighborhoodId, radius, animal }}
        onSearch={(next) => change({ town: next.neighborhoodId || (own ? EVERYWHERE : ""), radius: next.neighborhoodId && next.radius !== DEFAULT_RADIUS ? next.radius : "", animal: next.animal })} />
      <section aria-busy={loading}>
        <ListTabs label="글 종류" tabs={KIND_TABS} value={kind} onChange={(next) => change({ kind: next })}>{!loading && !requestError ? <span className="toolbar-end toolbar-note">{alerts.length}개{more ? " 이상" : ""}</span> : null}</ListTabs>
        <ListState loading={loading} error={requestError ? "찾습니다 글을 불러오지 못했습니다." : null} onRetry={retry} empty={alerts.length ? null : query || animal ? "맞는 글이 없습니다. 조건을 바꿔 찾아보세요." : neighborhoodId ? "이 근처에는 등록된 글이 없습니다. 거리를 넓히거나 전체 지역으로 찾아보세요." : "등록된 글이 없습니다."}>
          <DataRows label="찾습니다 목록" lead={{ label: "상태", width: "64px" }} columns={[{ label: "동물", width: "96px" }, { label: "장소", width: "128px" }, { label: "마지막 확인", width: "76px", number: true }]}
            rows={alerts.map((item) => ({ key: item.id, href: `/lost-found/${item.id}`, lead: <AlertState alert={item} />, title: item.title, photo: item.imageUrl, cells: [animalKindLabel(item.animalKind), placeName(item), <time dateTime={item.lastSeenAt}>{formatListTime(item.lastSeenAt)}</time>] }))} />
        </ListState>
        {more}
        <BoardSearch label="찾습니다 검색" inputLabel="제목과 내용에서 검색" query={query} onSearch={(q) => change({ q })} />
      </section>
    </BoardPage>
  );
}

/** What is chosen here counts only after the button, so it starts again from every search that was made. */
function PlaceFilter({ applied, onSearch }: { applied: Filter; onSearch: (filter: Filter) => void }) {
  const { data: neighborhoods } = useNeighborhoods();
  const [neighborhoodId, setNeighborhoodId] = useState(applied.neighborhoodId);
  const [radius, setRadius] = useState(applied.radius);
  const [animal, setAnimal] = useState(applied.animal);
  return (
    <form className="filter-form narrow-filter" aria-label="동물과 동네로 찾기" onSubmit={(event) => { event.preventDefault(); onSearch({ neighborhoodId, radius, animal }); }}>
      <label><span>동물</span><select value={animal} onChange={(event) => setAnimal(event.target.value as LostAnimalKind | "")}><option value="">모든 동물</option>{ANIMAL_KINDS.map(([code, label]) => <option key={code} value={code}>{label}</option>)}</select></label>
      {neighborhoods?.length ? <NeighborhoodSelect label="동네" filter neighborhoods={neighborhoods} value={neighborhoodId} onChange={setNeighborhoodId} /> : null}
      {neighborhoodId ? <label><span>거리</span><select aria-label="검색 거리" value={radius} onChange={(event) => setRadius(event.target.value)}><option value="5000">5km 이내</option><option value="10000">10km 이내</option><option value="20000">20km 이내</option><option value="50000">50km 이내</option></select></label> : null}
      <button className="button button-soft" type="submit">찾기</button>
    </form>
  );
}

export function LostFoundAlertEditPage() {
  const { alertId = "" } = useParams();
  const { data: item, error } = useAbortableRequest<LostFoundAlert>((signal) => lostFoundApi.detail(alertId, signal), [alertId]);
  if (error) return <PageState message="수정할 글을 불러오지 못했습니다."><Link className="button button-soft" to={`/lost-found/${alertId}`}>글로</Link></PageState>;
  return item ? <LostFoundAlertFormPage item={item} /> : <PageState loading message="수정할 글을 불러오는 중..." />;
}

export function LostFoundAlertFormPage({ item }: { item?: LostFoundAlert }) {
  const navigate = useNavigate();
  const [text, setText, clearDraft] = useDraft(draftName("lost-found", item), {
    title: item?.title ?? "", description: item?.description ?? "", kind: (item?.kind ?? "LOST") as string, animal: (item?.animalKind ?? "DOG") as string,
    lastSeenAt: toDateTimeLocalValue(item ? new Date(item.lastSeenAt) : new Date()),
  }, ["kind", "animal", "lastSeenAt"]);
  const { title, description, lastSeenAt } = text;
  const kind = text.kind as LostFoundAlertKind;
  const animal = text.animal as LostAnimalKind;
  const { data: neighborhoods, error: neighborhoodsError, retry: retryNeighborhoods } = useNeighborhoods();
  const [place, setPlace] = useState(EMPTY_PLACE);
  const [error, setError] = useState<string | null>(null);
  const photos = usePhotos(item ? { id: item.id, kind: "LOST_FOUND" } : undefined);
  const [saving, setSaving] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const where = placeInput(place);
    // An edit keeps the old place unless a new one is chosen.
    if (!where && !item) { setError("동네를 골라 주세요."); return; }
    setSaving(true);
    setError(null);
    try {
      const input = { animalKind: animal, title: title.trim(), description: description.trim(), lastSeenAt: new Date(lastSeenAt).toISOString() };
      if (item) {
        await photos.save({ id: item.id, kind: "LOST_FOUND" });
        await lostFoundApi.update(item.id, { ...input, ...where, version: item.version });
        clearDraft();
        navigate(`/lost-found/${item.id}`, { replace: true });
      } else if (where) {
        const created = await lostFoundApi.create({ ...input, ...where, kind });
        clearDraft();
        await photos.finish({ id: created.id, kind: "LOST_FOUND" }, `/lost-found/${created.id}`);
      }
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) { navigate(`/login?next=${item ? `/lost-found/${item.id}/edit` : "/lost-found/new"}`); return; }
      setError(requestError instanceof PhotoError ? requestError.message : item ? editingError(requestError, "글을 고치지 못했습니다. 제목, 설명, 시각을 확인해 주세요.") : postingError(requestError, "글을 올리지 못했습니다. 제목, 설명, 장소, 시각을 확인해 주세요."));
    } finally {
      setSaving(false);
    }
  }

  const lost = kind === "LOST";
  return (
    <MemberFormPage title={item ? "찾습니다 글 수정" : "찾습니다 글 올리기"} note="위치는 고른 동네까지만 공개됩니다.">
      <BoardForm onSubmit={submit} error={error} cancelHref={item ? `/lost-found/${item.id}` : "/lost-found"} onCancel={item ? clearDraft : undefined} submitLabel={item ? "수정 저장" : "글 올리기"} pendingLabel={item ? "저장 중..." : "올리는 중..."} pending={saving}>
        <label>종류<select value={kind} disabled={Boolean(item)} onChange={(event) => setText({ ...text, kind: event.target.value })}><option value="LOST">잃어버렸어요</option><option value="FOUND">보호하고 있어요</option></select></label>
        <label>동물<select value={animal} onChange={(event) => setText({ ...text, animal: event.target.value })}>{ANIMAL_KINDS.map(([code, label]) => <option key={code} value={code}>{label}</option>)}</select></label>
        <label>제목<input required maxLength={120} placeholder={lost ? "예: 합정동에서 갈색 푸들을 찾습니다" : "예: 망원동에서 흰 고양이를 보호 중입니다"} value={title} onChange={(event) => setText({ ...text, title: event.target.value })} /></label>
        {neighborhoods ? <PlaceSelect label={lost ? "마지막으로 본 동네" : "발견한 동네"} required={!item} neighborhoods={neighborhoods} value={place} onChange={setPlace} /> : null}
        {neighborhoodsError ? <p className="field-help">동네 목록을 불러오지 못했습니다. <button className="comment-action" type="button" onClick={retryNeighborhoods}>다시 불러오기</button></p> : null}
        {item ? <p className="field-help">지금 위치는 {placeName(item)}입니다. 고르지 않으면 그대로 둡니다.</p> : null}
        <label>{lost ? "마지막으로 본 시각" : "발견한 시각"}<input required type="datetime-local" max={toDateTimeLocalValue(new Date())} value={lastSeenAt} onChange={(event) => setText({ ...text, lastSeenAt: event.target.value })} /></label>
        <label>설명<textarea required rows={8} maxLength={5000} placeholder="생김새, 목줄, 성격처럼 알아볼 수 있는 점을 적어 주세요" value={description} onChange={(event) => setText({ ...text, description: event.target.value })} /></label>
        <PhotoField photos={photos} />
      </BoardForm>
    </MemberFormPage>
  );
}

export function LostFoundExactLocationPage() {
  const { sightingId = "" } = useParams();
  const { data: location, error, loading } = useAbortableRequest<{ sightingId: string; latitude: number; longitude: number }>((signal) => lostFoundApi.exactLocation(sightingId, signal), [sightingId]);
  const alertId: string | undefined = useLocation().state?.alertId;
  const back = <Link className="button button-soft" to={alertId ? `/lost-found/${alertId}` : "/lost-found"}>{alertId ? "글로 돌아가기" : "찾습니다 목록"}</Link>;
  if (loading) return <PageState loading message="정확한 위치를 확인하는 중..." />;
  if (error || !location) return <PageState title="정확한 위치를 볼 수 없습니다" message="정확한 위치는 이 글을 올린 회원이, 글이 진행 중일 때만 볼 수 있습니다. 제보한 사람이 정확한 위치를 남기지 않았을 수도 있습니다.">{back}</PageState>;
  return (
    <main className="page page-state">
      <h1>정확한 목격 위치</h1>
      <dl className="fact-list"><div><dt>위도</dt><dd>{location.latitude}</dd></div><div><dt>경도</dt><dd>{location.longitude}</dd></div></dl>
      <p>이 조회는 접근 기록에 저장되었습니다. 지도를 열면 이 위치가 카카오맵에 전달됩니다.</p>
      <div className="post-actions post-actions-start"><a className="button button-primary" href={`https://map.kakao.com/link/map/${encodeURIComponent("목격 위치")},${location.latitude},${location.longitude}`} target="_blank" rel="noopener noreferrer">카카오맵으로 보기</a>{back}</div>
    </main>
  );
}
