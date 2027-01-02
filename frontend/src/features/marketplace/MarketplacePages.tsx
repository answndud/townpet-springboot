import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import {
  ApiError,
  marketplaceApi,
  type MarketplaceListing,
  type MarketplaceListingKind,
  type MarketplaceListingStatus,
} from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import AuthorName from "../../components/AuthorName";
import BoardPage, { BoardHeading, DataRows, FactList, ListState, ListTabs, PostHeader } from "../../components/BoardPage";
import BoardSearch, { searchFieldOf } from "../../components/BoardSearch";
import { BoardForm, MemberFormPage } from "../../components/FormPage";
import ContactMemoBox from "../../components/ContactMemoBox";
import ContentComments from "../../components/ContentComments";
import PostTools from "../../components/PostTools";
import PageState from "../../components/PageState";
import { PublicationAttachments } from "../publication/components/PublicationAttachments";
import PhotoField, { PhotoError, usePhotos } from "../../components/PhotoField";
import MyNeighborhoodFilter, { useMyNeighborhoodFilter } from "../neighborhood/MyNeighborhoodFilter";
import NeighborhoodField, { usePostNeighborhood } from "../neighborhood/NeighborhoodField";
import WriteLink from "../../components/WriteLink";
import { useExampleMembers } from "../../hooks/useExampleMembers";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { useLoadMore } from "../../hooks/useLoadMore";
import { formatDateTimeLong, formatListTime } from "../../utils/date";
import { setDynamicSeo } from "../../utils/seo";
import { postingError } from "../../utils/postingError";
import { draftName, useDraft } from "../../hooks/useDraft";

const KIND_LABELS: Record<MarketplaceListingKind, string> = {
  SELL: "판매",
  RENT: "대여",
  SHARE: "나눔",
  GROUP_BUY: "공동구매",
};
const STATUS_LABELS: Record<MarketplaceListingStatus, string> = {
  AVAILABLE: "거래 가능",
  RESERVED: "예약됨",
  COMPLETED: "거래 완료",
  CANCELLED: "취소됨",
};
function formatPrice(price: number | null) {
  return price === null ? "무료 나눔" : `${price.toLocaleString("ko-KR")}원`;
}

const KINDS = Object.keys(KIND_LABELS) as MarketplaceListingKind[];
/** A listing has one buyer, so new group buys are not offered. Old ones stay. */
const NEW_KINDS = KINDS.filter((kind) => kind !== "GROUP_BUY");
const KIND_TABS: Array<[MarketplaceListingKind | "", string]> = [["", "전체"], ...KINDS.map((kind): [MarketplaceListingKind, string] => [kind, KIND_LABELS[kind]])];

function ListingState({ status }: { status: MarketplaceListingStatus }) {
  return <strong className={status === "AVAILABLE" ? "state-label" : "state-label ended"}>{STATUS_LABELS[status]}</strong>;
}

export function MarketplaceListPage() {
  const [params, setParams] = useSearchParams();
  const kindParam = params.get("kind") ?? "";
  const kind = kindParam in KIND_LABELS ? kindParam as MarketplaceListingKind : "";
  const query = params.get("q") ?? "";
  const searchField = searchFieldOf(params.get("searchField"));
  const near = useMyNeighborhoodFilter();
  const { items: listings, error: requestError, loading, retry, more } = useLoadMore<MarketplaceListing>((cursor, signal) => marketplaceApi.list({ kind: kind || undefined, neighborhoodId: near.neighborhoodId, limit: 30, q: query, searchField: searchField === "ALL" ? "" : searchField, cursor }, signal), [kind, query, searchField, near.neighborhoodId]);

  function change(changes: Record<string, string>) {
    const next = new URLSearchParams(params);
    for (const [key, value] of Object.entries(changes)) {
      if (value) next.set(key, value); else next.delete(key);
    }
    setParams(next);
  }

  return (
    <BoardPage>
      <BoardHeading title="동네 거래" note="이웃끼리 반려용품을 사고팔거나 나누는 게시판입니다.">
        <WriteLink to="/marketplace/new">물품 등록</WriteLink>
      </BoardHeading>
      <section aria-busy={loading}>
        <ListTabs label="거래 유형" tabs={KIND_TABS} value={kind} onChange={(value) => change({ kind: value })}><MyNeighborhoodFilter filter={near} />{!loading && !requestError ? <span className="toolbar-end toolbar-note">{listings.length}개{more ? " 이상" : ""}</span> : null}</ListTabs>
        <ListState loading={loading} loadingText="거래 목록을 불러오는 중..." error={requestError ? "거래 목록을 불러오지 못했습니다." : null} onRetry={retry} empty={listings.length ? null : query ? "검색 결과가 없습니다. 다른 단어로 찾아보세요." : near.on ? `${near.label}로 올린 물품이 없습니다.` : "등록된 물품이 없습니다."}>
          <DataRows label="거래 목록" lead={{ label: "유형", width: "64px" }} columns={[{ label: "동네", width: "112px" }, { label: "상태", width: "72px" }, { label: "가격", width: "104px", number: true }, { label: "시간", width: "64px", number: true }]}
            rows={listings.map((item) => ({ key: item.id, href: `/marketplace/${item.id}`, lead: KIND_LABELS[item.kind], title: item.title, photo: item.imageUrl, cells: [item.neighborhoodName, <ListingState status={item.status} />, <strong className="row-price">{formatPrice(item.priceKrw)}</strong>, <time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time>] }))} />
        </ListState>
        {more}
        <BoardSearch label="거래 물품 검색" inputLabel="거래 검색" query={query} field={searchField} onSearch={(q, field) => change({ q, searchField: field === "ALL" ? "" : field })} />
      </section>
    </BoardPage>
  );
}

export function MarketplaceDetailPage() {
  const { listingId = "" } = useParams();
  const navigate = useNavigate();
  const { member } = useAuth();
  const examples = useExampleMembers();
  const { data: listing, error: requestError, loading, retry } = useAbortableRequest<MarketplaceListing>((signal) => marketplaceApi.detail(listingId, signal), [listingId]);
  const [changing, setChanging] = useState(false);
  const [buyers, setBuyers] = useState<Array<{ id: string; nickname: string }> | null>(null);
  const [buyer, setBuyer] = useState("");
  const [actionError, setActionError] = useState<string | null>(null);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "거래 정보를 찾을 수 없습니다." : requestError ? "거래 정보를 불러오지 못했습니다." : null;
  useEffect(() => {
    if (listing) setDynamicSeo({ title: listing.title, description: listing.description, canonicalPath: `/marketplace/${listing.id}` });
    else if (requestError) setDynamicSeo({ title: "페이지를 찾을 수 없습니다", description: error ?? "거래 정보를 불러오지 못했습니다.", canonicalPath: `/marketplace/${listingId}`, indexable: false });
  }, [error, listing, listingId, requestError]);

  /** With nobody in the comments there is no one to choose, so the listing is reserved at once. */
  async function reserve() {
    if (!listing || changing) return;
    setChanging(true); setActionError(null);
    let found: Array<{ id: string; nickname: string }>;
    try { found = await marketplaceApi.possibleBuyers(listing.id); }
    catch { setActionError("댓글을 쓴 회원을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요."); setChanging(false); return; }
    setChanging(false);
    if (found.length) { setBuyer(""); setBuyers(found); }
    else await changeStatus("RESERVED");
  }

  async function changeStatus(status: MarketplaceListingStatus, buyerMemberId: string | null = null) {
    if (!listing) return;
    setChanging(true); setActionError(null);
    try { await marketplaceApi.changeStatus(listing.id, status, listing.version, buyerMemberId); setBuyers(null); retry(); }
    catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) { navigate(`/login?next=/marketplace/${listing.id}`); return; }
      setActionError(requestError instanceof ApiError && requestError.status === 409 ? "지금 상태에서는 바꿀 수 없습니다. 새로고침해 주세요." : "거래 상태를 바꾸지 못했습니다.");
    } finally { setChanging(false); }
  }

  async function withdraw() {
    if (!listing || changing || !window.confirm("예약을 그만둘까요? 글쓴이에게 알림이 가고, 연락 메모는 볼 수 없게 됩니다.")) return;
    setChanging(true); setActionError(null);
    try { await marketplaceApi.withdraw(listing.id); retry(); }
    catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) { navigate(`/login?next=/marketplace/${listing.id}`); return; }
      setActionError(requestError instanceof ApiError && requestError.status === 409 ? "이미 끝났거나 취소된 예약입니다. 새로고침해 주세요." : "예약을 그만두지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally { setChanging(false); }
  }

  if (loading) return <PageState loading message="거래 정보를 불러오는 중..." />;
  if (!listing) return <PageState title={error ?? "거래 정보를 찾을 수 없습니다."}><Link className="button button-soft" to="/marketplace">거래 목록</Link></PageState>;
  const owner = member?.role === "MEMBER" && member.id === listing.ownerMemberId;
  const example = examples.has(listing.ownerMemberId);
  const open = listing.status === "AVAILABLE" || listing.status === "RESERVED";
  return (
    <BoardPage>
      <article className="post">
        <PostHeader board={{ label: "거래", href: "/marketplace" }} title={listing.title} meta={<><AuthorName id={listing.ownerMemberId} nickname={listing.authorNickname} /><time dateTime={listing.createdAt}>{formatDateTimeLong(listing.createdAt)}</time></>} />
        <FactList facts={[["가격", <strong className="price">{formatPrice(listing.priceKrw)}</strong>], ["유형", KIND_LABELS[listing.kind]], ...(listing.neighborhoodName ? [["동네", listing.neighborhoodName] as const] : []), ["상태", <ListingState status={listing.status} />]]} />
        <div className="post-body">{listing.description}</div>
        <PublicationAttachments kind="MARKETPLACE" id={listing.id} />
        {example ? <p className="post-note" role="note">예시로 올린 글은 실제로 거래할 수 없습니다.</p> : null}
        {actionError ? <p className="form-error" role="alert">{actionError}</p> : null}
        {owner && listing.status === "AVAILABLE" && buyers ? (
          <form className="form-box inline-form" aria-label="예약 처리" onSubmit={(event) => { event.preventDefault(); void changeStatus("RESERVED", buyer || null); }}>
            <label>거래 상대<select value={buyer} onChange={(event) => setBuyer(event.target.value)}><option value="">정하지 않음</option>{buyers.map((item) => <option key={item.id} value={item.id}>{item.nickname}</option>)}</select></label>
            <p className="field-help">댓글을 쓴 회원 중에서 고릅니다. 고른 회원에게 알림이 가고, 둘만 보는 연락 메모가 생깁니다.</p>
            <div className="form-buttons"><button className="button button-soft" type="button" onClick={() => setBuyers(null)}>취소</button><button className="button button-primary" type="submit" disabled={changing}>{changing ? "예약 중..." : "예약하기"}</button></div>
          </form>
        ) : owner && open ? (
          <div className="post-actions post-actions-start">
            {listing.status === "AVAILABLE" ? <button className="button button-primary" type="button" disabled={changing} onClick={() => void reserve()}>예약 처리</button> : <button className="button button-soft" type="button" disabled={changing} onClick={() => changeStatus("AVAILABLE")}>예약 취소</button>}
            <button className="button button-soft" type="button" disabled={changing} onClick={() => { if (window.confirm("거래 완료로 바꿀까요? 목록에서 빠지고 다른 회원은 이 글을 볼 수 없습니다. 나중에 다시 거래 가능으로 바꿀 수 있습니다.")) void changeStatus("COMPLETED"); }}>거래 완료</button>
            {listing.status === "AVAILABLE" ? <Link className="button button-soft" to={`/marketplace/${listing.id}/edit`}>수정</Link> : null}
            <button className="button button-danger" type="button" disabled={changing} onClick={() => { if (window.confirm("이 거래 글을 취소할까요? 목록에서 빠지고 다른 회원은 이 글을 볼 수 없습니다. 나중에 다시 거래 가능으로 바꿀 수 있습니다.")) void changeStatus("CANCELLED"); }}>게시글 취소</button>
          </div>
        ) : owner ? (
          <div className="post-actions post-actions-start"><button className="button button-soft" type="button" disabled={changing} onClick={() => void changeStatus("AVAILABLE")}>다시 거래 가능으로</button></div>
        ) : null}
        {listing.status === "RESERVED" && listing.viewerIsBuyer ? <div className="post-actions post-actions-start"><button className="button button-soft" type="button" disabled={changing} onClick={() => void withdraw()}>예약 그만두기</button></div> : null}
        {listing.status === "RESERVED" && member?.role === "MEMBER" ? <ContactMemoBox key={listing.version} kind="MARKETPLACE" agreementId={listing.id} /> : null}
        <PostTools kind="MARKETPLACE" id={listing.id} path={`/marketplace/${listing.id}`} authorMemberId={listing.ownerMemberId} onRemoved={() => navigate("/marketplace", { replace: true })} />
      </article>
      <ContentComments kind="MARKETPLACE" id={listing.id} path={`/marketplace/${listing.id}`} />
    </BoardPage>
  );
}

export function MarketplaceFormPage({ edit = false }: { edit?: boolean }) {
  const { listingId = "" } = useParams();
  const { data: item, error } = useAbortableRequest<MarketplaceListing | null>((signal) => edit ? marketplaceApi.detail(listingId, signal) : Promise.resolve(null), [edit, listingId]);
  if (error) return <PageState message="수정할 거래 정보를 불러오지 못했습니다."><Link className="button button-soft" to={`/marketplace/${listingId}`}>글로</Link></PageState>;
  if (edit && !item) return <PageState loading message="수정할 글을 불러오는 중..." />;
  return <MarketplaceForm item={item ?? undefined} />;
}

function MarketplaceForm({ item }: { item?: MarketplaceListing }) {
  const navigate = useNavigate();
  const [form, setForm, clearDraft] = useDraft(draftName("marketplace", item), {
    title: item?.title ?? "", description: item?.description ?? "", price: String(item?.priceKrw ?? ""), kind: (item?.kind ?? "SELL") as string,
  }, ["kind"]);
  const { title, description, price } = form;
  const kinds = item ? KINDS : NEW_KINDS;
  // A draft can still hold a kind that is no longer offered.
  const kind = kinds.find((option) => option === form.kind) ?? "SELL";
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const photos = usePhotos(item ? { id: item.id, kind: "MARKETPLACE" } : undefined);
  const [neighborhoodId, setNeighborhoodId] = usePostNeighborhood(item ? item.neighborhoodId ?? null : undefined);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const priceKrw = kind === "SHARE" ? null : Number(price);
    const invalidPrice = kind !== "SHARE" && (priceKrw === null || !Number.isInteger(priceKrw) || priceKrw < 0);
    if (!title.trim() || !description.trim() || invalidPrice) { setError("제목과 설명을 적고, 가격은 0원 이상의 숫자로 입력해 주세요."); return; }
    // A province without a city is not a neighborhood yet.
    if (!event.currentTarget.reportValidity()) return;
    setSubmitting(true); setError(null);
    try {
      const input = { kind, title: title.trim(), description: description.trim(), priceKrw, neighborhoodId: neighborhoodId || null };
      if (item) {
        await photos.save({ id: item.id, kind: "MARKETPLACE" });
        await marketplaceApi.update(item.id, { ...input, version: item.version });
        clearDraft();
        navigate(`/marketplace/${item.id}`, { replace: true });
      } else {
        const created = await marketplaceApi.create(input);
        clearDraft();
        await photos.finish({ id: created.id, kind: "MARKETPLACE" }, `/marketplace/${created.id}`);
      }
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.status === 401) { navigate(`/login?next=${item ? `/marketplace/${item.id}/edit` : "/marketplace/new"}`); return; }
      setError(requestError instanceof PhotoError ? requestError.message : requestError instanceof ApiError && requestError.status === 409 ? "예약된 글은 거래 조건을 바꿀 수 없습니다." : postingError(requestError, "글을 저장하지 못했습니다. 잠시 후 다시 시도해 주세요."));
    } finally { setSubmitting(false); }
  }

  return (
    <MemberFormPage title={item ? "거래 글 수정" : "새 거래 글"} note="누구나 볼 수 있는 글입니다. 연락처나 계좌번호는 적지 마세요.">
      <BoardForm onSubmit={submit} noValidate error={error} cancelHref={item ? `/marketplace/${item.id}` : "/marketplace"} onCancel={item ? clearDraft : undefined} submitLabel={item ? "수정 저장" : "등록"} pendingLabel="저장 중..." pending={submitting}>
        <label>거래 유형<select value={kind} disabled={Boolean(item)} onChange={(event) => setForm({ ...form, kind: event.target.value })}>{kinds.map((option) => <option key={option} value={option}>{KIND_LABELS[option]}</option>)}</select></label>
        <label>제목<input maxLength={120} value={title} onChange={(event) => setForm({ ...form, title: event.target.value })} /></label>
        {kind === "SHARE" ? null : <label>가격(원)<input type="number" inputMode="numeric" min="0" step="1" value={price} onChange={(event) => setForm({ ...form, price: event.target.value })} /></label>}
        <NeighborhoodField value={neighborhoodId} onChange={setNeighborhoodId} />
        <label>설명<textarea rows={8} maxLength={5000} value={description} onChange={(event) => setForm({ ...form, description: event.target.value })} /></label>
        <PhotoField photos={photos} />
      </BoardForm>
    </MemberFormPage>
  );
}
