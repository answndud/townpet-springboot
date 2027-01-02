import { Link } from "react-router-dom";
import { catalogAdminApi } from "./api/admin";
import { type Neighborhood } from "./api/client";
import AdminCatalog, { type CatalogField } from "./components/AdminCatalog";

const FIELDS: CatalogField[] = [
  { name: "slug", label: "주소 이름", fixed: true, maxLength: 80, help: "동네 화면 주소에 쓰입니다. 영어 소문자, 숫자, - 만 쓸 수 있고 나중에 못 바꿉니다. 예: seoul-jongno" },
  { name: "name", label: "이름", maxLength: 120 },
];

export default function AdminNeighborhoodsPage() {
  return <AdminCatalog<Neighborhood> title="동네" noun="동네" path="neighborhoods" fields={FIELDS} load={(signal) => catalogAdminApi.neighborhoods(signal)} idOf={(item) => item.id}
    valuesOf={(item) => ({ slug: item.slug, name: item.name })}
    entry={(item) => ({ title: <Link to={`/towns/${item.slug}`}>{item.name}</Link>, state: <span className="entry-id">{item.slug}</span> })} />;
}
