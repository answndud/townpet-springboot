import { useState } from "react";
import { useParams } from "react-router-dom";
import { suspensionLabel } from "./AdminMembersPage";
import { adminMemberApi } from "./api/admin";
import { type AdminMemberDetail } from "./api/client";
import AdminPage, { ReviewState, actionLabel, targetLabel, useModeratorRedirect } from "./components/AdminPage";
import { DataRows, FactList, ListState } from "./components/BoardPage";
import MemberActionForm from "./components/MemberActionForm";
import { SectionHeading } from "./components/PostRows";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { formatDateOnly, formatDateTime } from "./utils/date";

const REASONS: Record<string, string> = { SPAM: "스팸·광고", ABUSE: "욕설·괴롭힘", PRIVACY: "개인정보", ILLEGAL: "불법 정보", OTHER: "기타" };
const KIND = { label: "종류", width: "90px" };
const DATE = { label: "날짜", width: "150px" };

export default function AdminMemberPage() {
  const { memberId = "" } = useParams();
  const [actionError, setActionError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const { data, error, loading, retry } = useAbortableRequest<AdminMemberDetail>((signal) => adminMemberApi.get(memberId, signal), [memberId]);
  useModeratorRedirect(error);
  const member = data?.member;

  return (
    <AdminPage title={member?.nickname ?? "회원"} back={{ label: "회원 찾기", href: "/admin/members" }} error={actionError} notice={notice}>
      <ListState loading={loading && !data} error={error ? "회원을 불러오지 못했습니다." : null} onRetry={retry}>
        {data && member ? <>
          <FactList facts={[
            ...(member.email ? [["이메일", member.email] as const] : []),
            ["가입일", formatDateOnly(member.joinedAt)],
            ["상태", member.deletedAt ? `${formatDateOnly(member.deletedAt)} 탈퇴` : suspensionLabel(member)],
            ...(member.suspensionReason ? [["정지 사유", member.suspensionReason] as const] : []),
          ]} />
          {member.role === "MODERATOR" ? null : <MemberActionForm member={member.id} suspended={member.suspended} left={Boolean(member.deletedAt)} onDone={retry} onError={setActionError} onNotice={setNotice} />}
          <section>
            <SectionHeading title="조치 기록" />
            {data.actions.length ? <DataRows label="조치 기록" lead={KIND} title="사유" columns={[{ label: "조치", width: "130px" }, DATE]} rows={data.actions.map((item) => ({ key: item.id, lead: targetLabel(item.targetType), title: item.reason ?? "사유 없음", cells: [actionLabel(item.action), formatDateTime(item.createdAt)] }))} /> : <p className="list-state">조치한 기록이 없습니다.</p>}
          </section>
          <section>
            <SectionHeading title="받은 신고" />
            {data.reports.length ? <DataRows label="받은 신고" lead={KIND} title="이유" columns={[{ label: "상태", width: "90px" }, DATE]} rows={data.reports.map((item) => ({ key: item.id, lead: targetLabel(item.targetType), href: `/admin/reports/${item.id}`, title: REASONS[item.reason] ?? item.reason, cells: [<ReviewState status={item.status} />, formatDateTime(item.createdAt)] }))} /> : <p className="list-state">받은 신고가 없습니다.</p>}
          </section>
          <section>
            <SectionHeading title="쓴 글" />
            {data.posts.length ? <DataRows label="쓴 글" lead={KIND} columns={[{ label: "상태", width: "90px" }, DATE]} rows={data.posts.map((item) => ({ key: item.id, lead: targetLabel(item.kind), href: item.hidden ? undefined : item.path, title: item.title, cells: [item.hidden ? "안 보임" : "공개", formatDateTime(item.createdAt)] }))} /> : <p className="list-state">쓴 글이 없습니다.</p>}
          </section>
        </> : null}
      </ListState>
    </AdminPage>
  );
}
