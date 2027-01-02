import { Link } from "react-router-dom";
import { apiFetch, type Inquiry } from "./api/client";
import BoardPage, { BoardHeading, Entry, ListState } from "./components/BoardPage";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateTime } from "./utils/date";

type MyInquiry = Pick<Inquiry, "id" | "kind" | "title" | "body" | "status" | "answer" | "createdAt">;
const STATES = { OPEN: "확인 전", REVIEWED: "처리 완료", REJECTED: "반영 안 함" };

export function Answer({ text }: { text: string }) {
  return <div className="inquiry-answer"><strong>운영자 답변</strong><p className="entry-body">{text}</p></div>;
}

export default function MyInquiriesPage() {
  const { data, error, loading, retry } = useAbortableRequest<MyInquiry[]>((signal) => apiFetch("/api/corrections/mine", { signal }), []);
  return (
    <BoardPage>
      <BoardHeading title="내 문의" note="보낸 문의와 운영자의 답변입니다."><Link className="button button-soft" to="/contact">문의하기</Link></BoardHeading>
      <section className="ruled-list" aria-busy={loading}>
        <ListState loading={loading} loadingText="문의를 불러오는 중..." error={error ? "문의를 불러오지 못했습니다." : null} onRetry={retry} empty={data?.length ? null : "보낸 문의가 없습니다."}>
          <ul className="entry-list" aria-label="내 문의 목록">
            {(data ?? []).map((item) => (
              <Entry key={item.id} title={item.title} state={<strong className={item.status === "OPEN" ? "state-label" : "state-label ended"}>{STATES[item.status]}</strong>}
                meta={<><span>{item.kind === "INQUIRY" ? "문의" : "정정"}</span><time dateTime={item.createdAt}>{formatDateTime(item.createdAt)}</time></>}
                below={item.answer ? <Answer text={item.answer} /> : undefined}>{item.body}</Entry>
            ))}
          </ul>
        </ListState>
      </section>
    </BoardPage>
  );
}
