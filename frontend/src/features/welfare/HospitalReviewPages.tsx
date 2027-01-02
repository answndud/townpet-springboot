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

function Rating({ value }: { value: number }) {
  return <span className="rating" role="img" aria-label={`5점 중 ${value}점`}>{"★".repeat(value)}<span>{"★".repeat(5 - value)}</span></span>;
}

export function HospitalReviewListPage() {
  const [params, setParams] = useSearchParams();
  const query = params.get("q") ?? "";
  const { items: reviews, error, loading, retry, more } = useLoadMore<HospitalReview>((cursor, signal) => hospitalReviewApi.list({ hospital: query, cursor }, signal), [query]);
  return (
    <BoardPage>
      <BoardHeading title="동물병원 후기" note="직접 다녀온 병원의 진료와 응대를 적는 게시판입니다.">
        <WriteLink to="/hospital-reviews/new" guestLabel="로그인하고 후기 쓰기">후기 쓰기</WriteLink>
      </BoardHeading>
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="병원 후기를 불러오는 중..." error={error ? "병원 후기를 불러오지 못했습니다." : null} onRetry={retry} empty={reviews.length ? null : query ? "검색 결과가 없습니다. 다른 병원 이름으로 찾아보세요." : "아직 후기가 없습니다."}>
          <DataRows label="병원 후기 목록" title="병원" lead={{ label: "평점", width: "88px" }} columns={[{ label: "주소", width: "200px" }, { label: "작성일", width: "76px" }]}
            rows={reviews.map((item) => ({ key: item.id, href: `/hospital-reviews/${item.id}`, lead: <Rating value={item.rating} />, title: item.hospitalName, cells: [item.address, <time dateTime={item.createdAt}>{formatListTime(item.createdAt)}</time>] }))} />
        </ListState>
        {more}
        <BoardSearch label="동물병원 후기 검색" inputLabel="병원 검색" query={query} onSearch={(q) => setParams(q ? { q } : {})} />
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
  const error = requestError instanceof ApiError && requestError.status === 404 ? "후기를 찾을 수 없습니다." : requestError ? "후기를 불러오지 못했습니다." : null;
  useEffect(() => {
    if (item) setDynamicSeo({ title: `${item.hospitalName} 후기`, description: item.body, canonicalPath: path });
    else if (error) setDynamicSeo({ title: "페이지를 찾을 수 없습니다", description: error, canonicalPath: path, indexable: false });
  }, [error, item, path]);
  async function remove() {
    if (deleting || !window.confirm("이 후기를 삭제할까요? 되돌릴 수 없습니다.")) return;
    setDeleting(true); setActionError(null);
    try { await hospitalReviewApi.remove(reviewId); navigate("/hospital-reviews", { replace: true }); }
    catch (failure) {
      if (failure instanceof ApiError && failure.status === 401) navigate(`/login?next=${path}`);
      else setActionError("후기를 삭제하지 못했습니다.");
      setDeleting(false);
    }
  }
  if (error && !item) return <PageState message={error}><Link className="button button-soft" to="/hospital-reviews">병원 후기 목록</Link></PageState>;
  if (!item) return <PageState loading message="후기를 불러오는 중..." />;
  return (
    <BoardPage>
      <article className="post">
        <PostHeader board={{ label: "병원 후기", href: "/hospital-reviews" }} title={item.hospitalName} meta={<><AuthorName id={item.authorMemberId} nickname={item.authorNickname} /><time dateTime={item.createdAt}>{formatDateTimeLong(item.createdAt)}</time></>} />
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
  if (error) return <PageState message="수정할 후기를 불러오지 못했습니다."><Link className="button button-soft" to={`/hospital-reviews/${reviewId}`}>후기로</Link></PageState>;
  return item ? <HospitalReviewFormPage item={item} /> : <PageState loading message="수정할 후기를 불러오는 중..." />;
}

export function HospitalReviewFormPage({ item }: { item?: HospitalReview }) {
  const navigate = useNavigate();
  const [form, setForm, clearDraft] = useDraft(draftName("hospital-review", item), item
    ? { hospitalName: item.hospitalName, address: item.address, rating: String(item.rating), body: item.body }
    : { hospitalName: "", address: "", rating: "5", body: "" });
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
      else if (item) setError(editingError(failure, "후기를 고치지 못했습니다."));
      else setError(failure instanceof ApiError && failure.status === 409 ? "같은 병원에는 한 번만 후기를 작성할 수 있습니다." : postingError(failure, "후기를 등록하지 못했습니다."));
    } finally { setSaving(false); }
  }
  return (
    <MemberFormPage title={item ? "병원 후기 수정" : "병원 후기 쓰기"}>
      <BoardForm onSubmit={submit} error={error} cancelHref={item ? `/hospital-reviews/${item.id}` : "/hospital-reviews"} onCancel={item ? clearDraft : undefined} submitLabel={item ? "수정 저장" : "등록"} pendingLabel="저장 중..." pending={saving}>
        <div className="field-pair">
          <label>병원명<input required maxLength={160} value={form.hospitalName} onChange={(event) => setForm({ ...form, hospitalName: event.target.value })} /></label>
          <label>평점<select value={form.rating} onChange={(event) => setForm({ ...form, rating: event.target.value })}>{[5, 4, 3, 2, 1].map((rating) => <option key={rating} value={rating}>{rating}점</option>)}</select></label>
        </div>
        <label>주소<input required maxLength={240} value={form.address} onChange={(event) => setForm({ ...form, address: event.target.value })} /></label>
        <label>후기<textarea required rows={8} maxLength={5000} value={form.body} onChange={(event) => setForm({ ...form, body: event.target.value })} /></label>
      </BoardForm>
    </MemberFormPage>
  );
}
