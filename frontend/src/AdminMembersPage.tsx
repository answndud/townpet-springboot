import { useState, type FormEvent } from "react";
import { adminMemberApi } from "./api/admin";
import { type AdminMember } from "./api/client";
import AdminPage, { useModeratorRedirect } from "./components/AdminPage";
import { DataRows, ListState } from "./components/BoardPage";
import { useLoadMore } from "./hooks/useLoadMore";
import { formatDateOnly } from "./utils/date";

export function suspensionLabel(member: AdminMember) {
  if (member.deletedAt) return "탈퇴";
  if (!member.suspended) return member.role === "MODERATOR" ? "운영자" : "이용 중";
  return member.suspendedUntil ? `${formatDateOnly(member.suspendedUntil)}까지 정지` : "영구 정지";
}

export default function AdminMembersPage() {
  const [text, setText] = useState("");
  const [search, setSearch] = useState({ query: "", suspendedOnly: false });
  const { items: members, error, loading, retry, more } = useLoadMore<AdminMember>((cursor, signal) => adminMemberApi.search(search.query, search.suspendedOnly, cursor, signal), [search]);
  useModeratorRedirect(error);

  function submit(event: FormEvent) {
    event.preventDefault();
    setSearch((current) => ({ ...current, query: text.trim() }));
  }

  return (
    <AdminPage title="회원 찾기" note="최근에 가입한 회원부터 보입니다.">
      <form className="inline-form" role="search" aria-label="회원 찾기" onSubmit={submit}>
        <label>닉네임이나 이메일<input maxLength={320} autoComplete="off" value={text} onChange={(event) => setText(event.target.value)} /></label>
        <label className="check-line"><input type="checkbox" checked={search.suspendedOnly} onChange={(event) => setSearch((current) => ({ ...current, suspendedOnly: event.target.checked }))} />정지 중인 회원만</label>
        <button className="button button-primary" type="submit">찾기</button>
      </form>
      <section aria-busy={loading}>
        <ListState loading={loading} error={error ? "회원을 불러오지 못했습니다." : null} onRetry={retry} empty={members.length ? null : "맞는 회원이 없습니다."}>
          <DataRows label="회원" title="닉네임" columns={[{ label: "이메일", width: "minmax(0,1fr)" }, { label: "가입일", width: "100px" }, { label: "상태", width: "150px" }]}
            rows={members.map((member) => ({ key: member.id, href: `/admin/members/${member.id}`, title: member.nickname, cells: [member.email ?? "", formatDateOnly(member.joinedAt), suspensionLabel(member)] }))} />
        </ListState>
        {more}
      </section>
    </AdminPage>
  );
}
