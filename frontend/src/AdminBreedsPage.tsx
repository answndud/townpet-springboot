import { Link } from "react-router-dom";
import { catalogAdminApi } from "./api/admin";
import { type Breed } from "./api/client";
import AdminCatalog, { type CatalogField } from "./components/AdminCatalog";

const SPECIES = [["DOG", "강아지"], ["CAT", "고양이"], ["OTHER", "기타"]] as const;
const FIELDS: CatalogField[] = [
  { name: "code", label: "주소 이름", fixed: true, maxLength: 40, help: "품종 화면 주소에 쓰입니다. 영어 소문자, 숫자, - 만 쓸 수 있고 나중에 못 바꿉니다. 예: toy-poodle" },
  { name: "species", label: "종류", options: SPECIES },
  { name: "name", label: "이름", maxLength: 80 },
  { name: "description", label: "설명", rows: 3, maxLength: 500 },
];

export default function AdminBreedsPage() {
  return <AdminCatalog<Breed> title="품종 카탈로그" noun="품종" path="breeds" fields={FIELDS} load={(signal) => catalogAdminApi.breeds(signal)} idOf={(item) => item.code}
    valuesOf={(item) => ({ code: item.code, species: item.species, name: item.name, description: item.description })}
    entry={(item) => ({ title: <Link to={`/lounges/breeds/${item.code}`}>{item.name}</Link>, state: <span className="state-label ended">{SPECIES.find(([code]) => code === item.species)?.[1] ?? item.species}</span>, body: item.description })} />;
}
