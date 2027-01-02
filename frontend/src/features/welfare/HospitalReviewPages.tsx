import { StarField, TextArea } from "../../components/Fields";
import { FormEvent, useEffect, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { ApiError, hospitalReviewApi, type HospitalReview } from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import AuthorName from "../../components/AuthorName";
import BoardPage, { BoardHeading, DataRows, FactList, ListState, PostHeader } from "../../components/BoardPage";
import BoardSearch from "../../components/BoardSearch";
import { BoardForm, MemberFormPage } from "../../components/FormPage";
import PageState from "../../components/PageState";
import PostTools from "../../components/PostTools";
import WriteLink from "../../components/WriteLink";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { useLoadMore } from "../../hooks/useLoadMore";
import { draftName, useDraft } from "../../hooks/useDraft";
import { formatDateTimeLong, formatListTime } from "../../utils/date";
import { editingError, postingError } from "../../utils/postingError";
import { setDynamicSeo } from "../../utils/seo";
import ReviewTabs from "../community/ReviewTabs";

function Rating({ value }: { value: number }) {
  return <span className="rating" role="img" aria-label={`5점 중 ${value}점`}>{"★".repeat(value)}<span>{"★".repeat(5 - value)}</span></span>;
}

export function HospitalReviewListPage() {
  const [params, setParams] = useSearchParams();
  const query = params.get("q") ?? "";
  const { items: reviews, error, loading, retry, more } = useLoadMore<HospitalReview>((cursor, signal) => hospitalReviewApi.list({ hospital: query, cursor }, signal), [query]);
  return (
    <BoardPage>
      <BoardHeading title="병원 리뷰" note="직접 다녀온 병원의 진료와 응대를 적는 게시판입니다.">
        <WriteLink to="/hospital-reviews/new">리뷰 쓰기</WriteLink>
      </BoardHeading>
      <section aria-busy={loading}>
        <ReviewTabs current="HOSPITAL_REVIEW" />
        <ListState loading={loading} loadingText="병원 리뷰를 불러오는 중..." error={error ? "병원 리뷰를 불러오지 못했습니다." : null} onRetry={retry} empty={reviews.length ? null : query ? "검색 결과가 없습니다. 다른 병원 이름으로 찾아보세요." : "아직 리뷰가 없습니다."}>
          <DataRows label="병원 리뷰 목록" title="병원" lead={{ label: "평점", width: "88px" }} columns={[{ label: "주소", width: "200px" }, { label: "작성일", width: "76px" }]}
            rows={reviews.map((item) => ({ key: item.id, href: `/hospital-reviews/${item.id}`, lead: <Rating value={item.rating} />, title: item.hospitalName, cells: [item.address, <time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time>] }))} />
        </ListState>
        {more}
        <BoardSearch label="병원 리뷰 검색" inputLabel="병원 검색" query={query} onSearch={(q) => setParams(q ? { q } : {})} />
      </section>
    </BoardPage>
  );
}

export function HospitalReviewDetailPage() {
  const { reviewId = "" } = useParams();
  const navigate = useNavigate();
  const { member } = useAuth();
  const path = `/hospital-reviews/${reviewId}`;
  const { data: item, error: requestError } = useAbortableRequest<HospitalReview>((signal) => hospitalReviewApi.detail(reviewId, signal), [reviewId]);
  const [deleting, setDeleting] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "리뷰를 찾을 수 없습니다." : requestError ? "리뷰를 불러오지 못했습니다." : null;
  useEffect(() => {
    if (item) setDynamicSeo({ title: `${item.hospitalName} 리뷰`, description: item.body, canonicalPath: path });
    else if (error) setDynamicSeo({ title: "페이지를 찾을 수 없습니다", description: error, canonicalPath: path, indexable: false });
  }, [error, item, path]);
  async function remove() {
    if (deleting || !window.confirm("이 리뷰를 삭제할까요? 되돌릴 수 없습니다.")) return;
    setDeleting(true); setActionError(null);
    try { await hospitalReviewApi.remove(reviewId); navigate("/hospital-reviews", { replace: true }); }
    catch (failure) {
      if (failure instanceof ApiError && failure.status === 401) navigate(`/login?next=${path}`);
      else setActionError("리뷰를 삭제하지 못했습니다.");
      setDeleting(false);
    }
  }
  if (error && !item) return <PageState message={error}><Link className="button button-soft" to="/hospital-reviews">병원 리뷰 목록</Link></PageState>;
  if (!item) return <PageState loading message="리뷰를 불러오는 중..." />;
  return (
    <BoardPage>
      <article className="post">
        <PostHeader board={{ label: "병원 리뷰", href: "/hospital-reviews" }} title={item.hospitalName} meta={<><AuthorName id={item.authorMemberId} nickname={item.authorNickname} /><time dateTime={item.createdAt}>{formatDateTimeLong(item.createdAt)}</time></>} />
        <FactList facts={[["평점", <Rating value={item.rating} />], ["주소", item.address]]} />
        <div className="post-body">{item.body}</div>
        {actionError ? <p className="form-error" role="alert">{actionError}</p> : null}
        <PostTools kind="HOSPITAL_REVIEW" id={item.id} path={path} authorMemberId={item.authorMemberId} editable onRemoved={() => navigate("/hospital-reviews", { replace: true })}>
          {member?.role === "MEMBER" && member.id === item.authorMemberId ? <button className="danger" type="button" disabled={deleting} onClick={() => void remove()}>{deleting ? "삭제 중..." : "삭제"}</button> : null}
        </PostTools>
      </article>
    </BoardPage>
  );
}

export function HospitalReviewEditPage() {
  const { reviewId = "" } = useParams();
  const { data: item, error } = useAbortableRequest<HospitalReview>((signal) => hospitalReviewApi.detail(reviewId, signal), [reviewId]);
  if (error) return <PageState message="수정할 리뷰를 불러오지 못했습니다."><Link className="button button-soft" to={`/hospital-reviews/${reviewId}`}>리뷰로</Link></PageState>;
  return item ? <HospitalReviewFormPage item={item} /> : <PageState loading message="수정할 리뷰를 불러오는 중..." />;
}

export function HospitalReviewFormPage({ item }: { item?: HospitalReview }) {
  const navigate = useNavigate();
  const [form, setForm, clearDraft] = useDraft(draftName("hospital-review", item), item
    ? { hospitalName: item.hospitalName, address: item.address, rating: String(item.rating), body: item.body }
    : { hospitalName: "", address: "", rating: "", body: "" });
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  async function submit(event: FormEvent) {
    event.preventDefault();
    if (saving) return;
    setSaving(true); setError(null);
    try {
      const input = { hospitalName: form.hospitalName.trim(), address: form.address.trim(), body: form.body.trim(), rating: Number(form.rating) };
      const saved = item ? await hospitalReviewApi.update(item.id, { ...input, version: item.version }) : await hospitalReviewApi.create(input);
      clearDraft();
      navigate(`/hospital-reviews/${saved.id}`, { replace: true });
    } catch (failure) {
      if (failure instanceof ApiError && failure.status === 401) navigate(`/login?next=/hospital-reviews/${item ? `${item.id}/edit` : "new"}`);
      else if (item) setError(editingError(failure, "리뷰를 고치지 못했습니다."));
      else setError(failure instanceof ApiError && failure.status === 409 ? "같은 병원에는 한 번만 리뷰를 작성할 수 있습니다." : postingError(failure, "리뷰를 등록하지 못했습니다."));
    } finally { setSaving(false); }
  }
  return (
    <MemberFormPage title={item ? "병원 리뷰 수정" : "병원 리뷰 쓰기"}>
      {item ? null : <p className="field-help">병원이 아니라면 <Link className="inline-link" replace to="/posts/new?board=reviews">사료, 물건, 장소, 미용 리뷰</Link>로 써 주세요.</p>}
      <BoardForm onSubmit={submit} error={error} cancelHref={item ? `/hospital-reviews/${item.id}` : "/hospital-reviews"} onCancel={item ? clearDraft : undefined} submitLabel={item ? "수정 저장" : "등록"} pendingLabel="저장 중..." pending={saving}>
        <label>병원명<input required maxLength={160} value={form.hospitalName} onChange={(event) => setForm({ ...form, hospitalName: event.target.value })} /></label>
        <StarField label="평점" value={Number(form.rating)} onChange={(rating) => setForm({ ...form, rating: String(rating) })} />
        <label>주소<input required maxLength={240} value={form.address} onChange={(event) => setForm({ ...form, address: event.target.value })} /></label>
        <label>내용<TextArea required rows={4} maxLength={5000} value={form.body} onChange={(event) => setForm({ ...form, body: event.target.value })} /></label>
      </BoardForm>
    </MemberFormPage>
  );
}
