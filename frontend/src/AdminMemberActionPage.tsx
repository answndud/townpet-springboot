import { useState } from "react";
import AdminPage from "./components/AdminPage";
import MemberActionForm from "./components/MemberActionForm";

export default function AdminMemberActionPage() {
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  return (
    <AdminPage title="회원 조치" error={error} notice={notice}>
      <MemberActionForm onError={setError} onNotice={setNotice} />
    </AdminPage>
  );
}
