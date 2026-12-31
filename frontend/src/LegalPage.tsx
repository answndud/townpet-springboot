import { Link, useLocation } from "react-router-dom";
import { policyApi, type PublishedPolicy } from "./api/client";
import PageState from "./components/PageState";
import PolicyText from "./components/PolicyText";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateOnly } from "./utils/date";

const POLICIES = [["/terms", "TERMS", "이용약관"], ["/privacy", "PRIVACY", "개인정보 처리방침"], ["/rules", "RULES", "운영 원칙"]] as const;

export default function LegalPage() {
  const { pathname } = useLocation();
  const [path, key, name] = POLICIES.find(([path]) => path === pathname) ?? POLICIES[0];
  const { data: policy, error, retry } = useAbortableRequest<PublishedPolicy>((signal) => policyApi.get(key, signal), [key]);
  if (error) return <PageState title={name} message="내용을 불러오지 못했습니다."><button className="button button-soft" type="button" onClick={retry}>다시 시도</button></PageState>;
  if (!policy) return <PageState loading message={`${name} 불러오는 중...`} />;
  return (
    <main className="page form-page legal-page">
      <header className="form-heading"><h1>{policy.title}</h1>{policy.publishedAt ? <p>공개한 날 {formatDateOnly(policy.publishedAt)}</p> : null}{key === "RULES" ? <p>처리 결과에 동의하지 않으면 <Link to="/contact">문의하기</Link>로 알려 주세요.</p> : null}</header>
      <PolicyText body={policy.body} />
      <nav className="link-rows" aria-label="약관과 정책">{POLICIES.filter(([other]) => other !== path).map(([other, , label]) => <Link key={other} to={other}>{label}</Link>)}</nav>
    </main>
  );
}
