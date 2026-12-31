import { clientErrorApi, type ClientError } from "./api/client";
import AdminPage, { useModeratorRedirect } from "./components/AdminPage";
import { DataRows, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

export default function AdminClientErrorsPage() {
  const { data, error, loading, retry } = useAbortableRequest<ClientError[]>((signal) => clientErrorApi.list(signal), []);
  useModeratorRedirect(error);
  const items = data ?? [];
  return (
    <AdminPage title="화면 오류" note="이용자의 화면이 깨진 기록입니다. 누구였는지와 입력한 내용은 저장하지 않고, 30일이 지나면 지웁니다.">
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="기록을 불러오는 중..." error={error ? "화면 오류 기록을 불러오지 못했습니다." : null} onRetry={retry} empty={items.length ? null : "최근 30일 동안 깨진 화면이 없습니다."}>
          <DataRows label="화면 오류 목록" lead={{ label: "오류", width: "130px" }} title="화면 주소" columns={[{ label: "위치", width: "200px" }, { label: "횟수", width: "60px", number: true }, { label: "마지막", width: "170px" }]}
            rows={items.map((item) => ({ key: `${item.name} ${item.route} ${item.place}`, lead: item.name, title: item.route, href: item.route, cells: [item.place ?? "알 수 없음", item.times, <time dateTime={item.lastAt}>{formatDateTime(item.lastAt)}</time>] }))} />
        </ListState>
      </section>
    </AdminPage>
  );
}
