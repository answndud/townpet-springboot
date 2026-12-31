import PasswordForm from "./PasswordForm";
import AdminPage from "./components/AdminPage";

export default function AdminPasswordPage() {
  return (
    <AdminPage title="비밀번호 변경" note="운영자 계정은 메일로 비밀번호를 재설정할 수 없습니다. 새 비밀번호를 비밀번호 관리자에 먼저 저장한 뒤 바꾸세요.">
      <PasswordForm moderator />
    </AdminPage>
  );
}
