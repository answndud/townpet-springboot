import { FormEvent, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { ApiError, lostFoundApi, type LostAnimalKind, type LostFoundAlert, type LostFoundAlertKind } from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import BoardPage, { BoardHeading, DataRows, ListState, ListTabs } from "../../components/BoardPage";
import BoardSearch from "../../components/BoardSearch";
import { BoardForm, MemberFormPage } from "../../components/FormPage";
import PhotoField, { PhotoError, usePhotos } from "../../components/PhotoField";
import PageState from "../../components/PageState";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { useLoadMore } from "../../hooks/useLoadMore";
import { formatListTime, toDateTimeLocalValue } from "../../utils/date";
import { ANIMAL_KINDS, AlertState, animalKindLabel } from "./LostFoundRows";
import PlaceSelect, { EMPTY_PLACE, placePoint } from "./PlaceSelect";
import { SEARCH_REGIONS, approximateArea } from "./regions";
import { editingError, postingError } from "../../utils/postingError";
import { useDraft } from "../../hooks/useDraft";

const KIND_TABS = [["", "전체"], ["LOST", "찾는 중"], ["FOUND", "보호 중"]] as const;

export function LostFoundListPage() {
  const [kind, setKind] = useState<LostFoundAlertKind | "">("");
  const [region, setRegion] = useState("");
  const [radius, setRadius] = useState("5000");
  const [animal, setAnimal] = useState<LostAnimalKind | "">("");
  const [submitted, setSubmitted] = useState({ region: "", radius: "5000", animal: "" as LostAnimalKind | "" });
  const [query, setQuery] = useState("");
  const { member } = useAuth();
  const area = SEARCH_REGIONS.find((item) => item.label === submitted.region);
  const { items: alerts, error: requestError, loading, retry, more } = useLoadMore<LostFoundAlert>((cursor, signal) =>
    lostFoundApi.list({ kind: kind || undefined, animalKind: submitted.animal || undefined, q: query, latitude: area?.latitude, longitude: area?.longitude, radiusMeters: area ? Number(submitted.radius) : undefined, limit: 30, cursor }, signal),
  [kind, area, submitted.radius, submitted.animal, query]);

  return (
    <BoardPage>
      <BoardHeading title="찾습니다" note="잃어버린 동물과 보호 중인 동물을 알리는 게시판입니다.">
        {member?.role !== "MODERATOR" ? <Link className="button button-primary" to="/lost-found/new">글 올리기</Link> : null}
      </BoardHeading>
      <form className="filter-form" aria-label="동물과 동네로 찾기" onSubmit={(event) => { event.preventDefault(); setSubmitted({ region, radius, animal }); }}>
        <label>동물<select value={animal} onChange={(event) => setAnimal(event.target.value as LostAnimalKind | "")}><option value="">모든 동물</option>{ANIMAL_KINDS.map(([code, label]) => <option key={code} value={code}>{label}</option>)}</select></label>
        <label>동네<select aria-label="동네 선택" value={region} onChange={(event) => setRegion(event.target.value)}><option value="">전체 지역</option>{SEARCH_REGIONS.map((item) => <option key={item.label}>{item.label}</option>)}</select></label>
        <label>거리<select aria-label="검색 거리" value={radius} onChange={(event) => setRadius(event.target.value)}><option value="2000">2km 이내</option><option value="5000">5km 이내</option><option value="10000">10km 이내</option></select></label>
        <button className="button button-soft" type="submit">찾기</button>
      </form>
      <section aria-busy={loading}>
        <ListTabs label="글 종류" tabs={KIND_TABS} value={kind} onChange={setKind}>{!loading && !requestError ? <span className="toolbar-end toolbar-note">{alerts.length}개{more ? " 이상" : ""}</span> : null}</ListTabs>
        <ListState loading={loading} error={requestError ? "찾습니다 글을 불러오지 못했습니다." : null} onRetry={retry} empty={alerts.length ? null : query || submitted.animal ? "맞는 글이 없습니다. 조건을 바꿔 찾아보세요." : area ? "이 근처에는 등록된 글이 없습니다. 거리를 넓혀 보세요." : "등록된 글이 없습니다."}>
          <DataRows label="찾습니다 목록" lead={{ label: "상태", width: "64px" }} columns={[{ label: "동물", width: "96px" }, { label: "장소", width: "128px" }, { label: "마지막 확인", width: "76px", number: true }]}
            rows={alerts.map((item) => ({ key: item.id, href: `/lost-found/${item.id}`, lead: <AlertState alert={item} />, title: item.title, photo: item.imageUrl, cells: [animalKindLabel(item.animalKind), approximateArea(item.approximateLocation), <time dateTime={item.lastSeenAt}>{formatListTime(item.lastSeenAt)}</time>] }))} />
        </ListState>
        {more}
        <BoardSearch label="찾습니다 검색" inputLabel="제목과 내용에서 검색" query={query} onSearch={setQuery} />
      </section>
    </BoardPage>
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
  const [kind, setKind] = useState<LostFoundAlertKind>(item?.kind ?? "LOST");
  const [animal, setAnimal] = useState<LostAnimalKind>(item?.animalKind ?? "DOG");
  // The place is not kept: it may be someone's exact position.
  const [text, setText, clearDraft] = useDraft(item ? null : "lost-found", { title: item?.title ?? "", description: item?.description ?? "" });
  const { title, description } = text;
  const [place, setPlace] = useState(EMPTY_PLACE);
  const [lastSeenAt, setLastSeenAt] = useState(() => toDateTimeLocalValue(item ? new Date(item.lastSeenAt) : new Date()));
  const [error, setError] = useState<string | null>(null);
  const photos = usePhotos(item ? { id: item.id, kind: "LOST_FOUND" } : undefined);
  const [saving, setSaving] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const point = placePoint(place);
    // An edit keeps the old place unless a new one is chosen.
    if (!point && !(item && !place.name)) { setError(place.name ? "위도와 경도를 숫자로 입력해 주세요." : "동네를 골라 주세요."); return; }
    setSaving(true);
    setError(null);
    try {
      const input = { animalKind: animal, title: title.trim(), description: description.trim(), lastSeenAt: new Date(lastSeenAt).toISOString() };
      if (item) {
        await photos.save({ id: item.id, kind: "LOST_FOUND" });
        await lostFoundApi.update(item.id, { ...input, ...point, version: item.version });
        navigate(`/lost-found/${item.id}`);
      } else if (point) {
        const created = await lostFoundApi.create({ ...input, ...point, kind });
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
    <MemberFormPage title={item ? "찾습니다 글 수정" : "찾습니다 글 올리기"} note="공개되는 위치는 약 250m 범위로 흐려집니다.">
      <BoardForm onSubmit={submit} error={error} cancelHref={item ? `/lost-found/${item.id}` : "/lost-found"} submitLabel={item ? "수정 저장" : "글 올리기"} pendingLabel={item ? "저장 중..." : "올리는 중..."} pending={saving}>
        <label>종류<select value={kind} disabled={Boolean(item)} onChange={(event) => setKind(event.target.value as LostFoundAlertKind)}><option value="LOST">잃어버렸어요</option><option value="FOUND">보호하고 있어요</option></select></label>
        <label>동물<select value={animal} onChange={(event) => setAnimal(event.target.value as LostAnimalKind)}>{ANIMAL_KINDS.map(([code, label]) => <option key={code} value={code}>{label}</option>)}</select></label>
        <label>제목<input required maxLength={120} placeholder={lost ? "예: 합정동에서 갈색 푸들을 찾습니다" : "예: 망원동에서 흰 고양이를 보호 중입니다"} value={title} onChange={(event) => setText({ ...text, title: event.target.value })} /></label>
        <PlaceSelect label={lost ? "마지막으로 본 동네" : "발견한 동네"} value={place} onChange={setPlace} />
        {item ? <p className="field-help">지금 위치는 {approximateArea(item.approximateLocation)}입니다. 고르지 않으면 그대로 둡니다.</p> : null}
        <label>{lost ? "마지막으로 본 시각" : "발견한 시각"}<input required type="datetime-local" max={toDateTimeLocalValue(new Date())} value={lastSeenAt} onChange={(event) => setLastSeenAt(event.target.value)} /></label>
        <label>설명<textarea required rows={8} maxLength={5000} placeholder="생김새, 목줄, 성격처럼 알아볼 수 있는 점을 적어 주세요" value={description} onChange={(event) => setText({ ...text, description: event.target.value })} /></label>
        <PhotoField photos={photos} />
      </BoardForm>
    </MemberFormPage>
  );
}

export function LostFoundExactLocationPage() {
  const { sightingId = "" } = useParams();
  const { data: location, error, loading } = useAbortableRequest<{ sightingId: string; latitude: number; longitude: number }>((signal) => lostFoundApi.exactLocation(sightingId, signal), [sightingId]);
  const back = <Link className="button button-soft" to="/lost-found">찾습니다 목록</Link>;
  if (loading) return <PageState loading message="정확한 위치를 확인하는 중..." />;
  if (error || !location) return <PageState title="정확한 위치를 볼 수 없습니다" message="제보한 사람이 정확한 위치를 남기지 않았거나, 이 글을 올린 회원이 아닙니다.">{back}</PageState>;
  return (
    <main className="page page-state">
      <h1>정확한 목격 위치</h1>
      <dl className="fact-list"><div><dt>위도</dt><dd>{location.latitude}</dd></div><div><dt>경도</dt><dd>{location.longitude}</dd></div></dl>
      <p>이 조회는 접근 기록에 저장되었습니다.</p>
      <div className="post-actions post-actions-start">{back}</div>
    </main>
  );
}
