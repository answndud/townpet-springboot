import { Link } from "react-router-dom";
import { localResourceApi, type LocalResource } from "./api/client";
import AdminCatalog, { type CatalogField } from "./components/AdminCatalog";

const KINDS = [["LOCAL_GUIDE", "지역 가이드"], ["WELFARE", "복지 안내"], ["CARE", "케어 가이드"]] as const;
const FIELDS: CatalogField[] = [
  { name: "kind", label: "유형", options: KINDS },
  { name: "title", label: "제목", maxLength: 160 },
  { name: "summary", label: "요약", rows: 2, maxLength: 500 },
  { name: "content", label: "내용", rows: 10, maxLength: 10000 },
  { name: "sourceName", label: "출처", maxLength: 120 },
  { name: "sourceUrl", label: "원문 주소 (선택)", optional: true, maxLength: 500, help: "https:// 로 시작하는 주소만 쓸 수 있습니다." },
];

export default function AdminGuidesPage() {
  return <AdminCatalog<LocalResource> title="가이드" noun="가이드" path="guides" fields={FIELDS} load={(signal) => localResourceApi.list(undefined, "", signal)} idOf={(item) => item.id}
    valuesOf={(item) => ({ kind: item.kind, title: item.title, summary: item.summary, content: item.content, sourceName: item.sourceName, sourceUrl: item.sourceUrl ?? "" })}
    entry={(item) => ({ title: <Link to={`/guides/${item.id}`}>{item.title}</Link>, state: <span className="state-label ended">{KINDS.find(([code]) => code === item.kind)?.[1]}</span>, body: item.summary })} />;
}
