import { useEffect } from "react";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { ApiError, localResourceApi, type LocalResource, type LocalResourceKind } from "../../api/client";
import BoardPage, { BoardHeading, DataRows, ListState, ListTabs, PostHeader } from "../../components/BoardPage";
import BoardSearch from "../../components/BoardSearch";
import PageState from "../../components/PageState";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";
import { formatDateOnly, formatListTime } from "../../utils/date";
import { setDynamicSeo } from "../../utils/seo";

const labels: Record<LocalResourceKind, string> = { LOCAL_GUIDE: "지역 가이드", WELFARE: "복지 안내", CARE: "케어 가이드" };

function publicSourceUrl(value: string | null | undefined): string | null {
  if (!value) return null;
  try {
    const url = new URL(value);
    return url.protocol === "https:" && !url.hostname.endsWith(".example") ? value : null;
  } catch {
    return null;
  }
}

const KIND_TABS: Array<[LocalResourceKind | "", string]> = [["", "전체"], ["LOCAL_GUIDE", labels.LOCAL_GUIDE], ["WELFARE", labels.WELFARE], ["CARE", labels.CARE]];

export function LocalCareListPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const kindParam = searchParams.get("kind") ?? "";
  const kind = kindParam in labels ? kindParam as LocalResourceKind : "";
  const query = searchParams.get("q") ?? "";
  const { data: loadedItems, error: requestError, loading, retry } = useAbortableRequest<LocalResource[]>((signal) => localResourceApi.list(kind || undefined, query, signal), [kind, query]);
  const items = loadedItems ?? [];
  const show = (nextKind: string, nextQuery: string) => setSearchParams({ ...(nextKind ? { kind: nextKind } : {}), ...(nextQuery ? { q: nextQuery } : {}) });

  return (
    <BoardPage>
      <BoardHeading title="우리 동네 반려생활 가이드" note="병원, 산책, 복지처럼 동네에서 필요한 정보를 모았습니다." />
      <section aria-busy={loading}>
        <ListTabs label="정보 유형" tabs={KIND_TABS} value={kind} onChange={(value) => show(value, query)} />
        <ListState loading={loading} loadingText="가이드를 불러오는 중..." error={requestError ? "정보를 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : query ? "검색 결과가 없습니다. 다른 단어로 찾아보세요." : "등록된 가이드가 없습니다."}>
          <DataRows label="가이드 목록" lead={{ label: "유형", width: "84px" }} columns={[{ label: "출처", width: "150px" }, { label: "업데이트", width: "72px", number: true }]}
            rows={items.map((item) => ({ key: item.id, href: `/guides/${item.id}`, lead: labels[item.kind], title: item.title, cells: [item.sourceName, <time dateTime={item.updatedAt}>{formatListTime(item.updatedAt)}</time>] }))} />
        </ListState>
        <BoardSearch label="지역 생활 정보 검색" inputLabel="정보 검색" query={query} onSearch={(next) => show(kind, next)} />
      </section>
    </BoardPage>
  );
}

export function LocalCareDetailPage() {
  const { resourceId = "" } = useParams();
  const { data: item, error: requestError } = useAbortableRequest<LocalResource>((signal) => localResourceApi.detail(resourceId, signal), [resourceId]);
  const error = requestError instanceof ApiError && requestError.status === 404 ? "정보를 찾을 수 없습니다." : requestError ? "정보를 불러오지 못했습니다." : null;
  const sourceUrl = publicSourceUrl(item?.sourceUrl);
  useEffect(() => {
    if (item) setDynamicSeo({ title: item.title, description: item.summary, canonicalPath: `/guides/${item.id}`, type: "article", dateModified: item.updatedAt, citationUrl: sourceUrl ?? undefined });
    else if (requestError) setDynamicSeo({ title: "페이지를 찾을 수 없습니다", description: error ?? "정보를 불러오지 못했습니다.", canonicalPath: `/guides/${resourceId}`, indexable: false });
  }, [error, item, requestError, resourceId, sourceUrl]);
  if (error) return <PageState message={error}><Link className="button button-soft" to="/guides">가이드 목록</Link></PageState>;
  if (!item) return <PageState loading message="정보를 불러오는 중..." />;
  return (
    <BoardPage>
      <article className="post">
        <PostHeader board={{ label: "가이드", href: "/guides" }} title={item.title} meta={<><span>{labels[item.kind]}</span><span>출처 {item.sourceName}</span><time dateTime={item.updatedAt}>{formatDateOnly(item.updatedAt)} 확인</time></>} />
        <div className="post-body"><p className="post-summary">{item.summary}</p>{item.content}</div>
        <div className="post-actions post-actions-start">
          {sourceUrl ? <a className="button button-primary" href={sourceUrl} rel="noreferrer noopener" target="_blank">원문 보기</a> : null}
          <Link className="button button-soft" to={`/corrections/new?about=${encodeURIComponent(item.title)}`}>틀린 정보 알리기</Link>
          <Link className="button button-soft" to="/guides">가이드 목록</Link>
        </div>
      </article>
    </BoardPage>
  );
}
