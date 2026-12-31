import { Link, useLocation } from "react-router-dom";
import { policyApi, type PublishedPolicy } from "./api/client";
import PageState from "./components/PageState";
import PolicyText from "./components/PolicyText";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateOnly } from "./utils/date";

export default function LegalPage() {
  const { pathname } = useLocation();
  const privacy = pathname === "/privacy";
  const name = privacy ? "개인정보 처리방침" : "이용약관";
  const { data: policy, error, retry } = useAbortableRequest<PublishedPolicy>((signal) => policyApi.get(privacy ? "PRIVACY" : "TERMS", signal), [privacy]);
  if (error) return <PageState title={name} message="내용을 불러오지 못했습니다."><button className="button button-soft" type="button" onClick={retry}>다시 시도</button></PageState>;
  if (!policy) return <PageState loading message={`${name}을 불러오는 중...`} />;
  return (
    <main className="page form-page legal-page">
      <header className="form-heading"><h1>{policy.title}</h1>{policy.publishedAt ? <p>공개한 날 {formatDateOnly(policy.publishedAt)}</p> : null}</header>
      <PolicyText body={policy.body} />
      <nav className="link-rows" aria-label="약관과 정책"><Link to={privacy ? "/terms" : "/privacy"}>{privacy ? "이용약관" : "개인정보 처리방침"}</Link></nav>
    </main>
  );
}
