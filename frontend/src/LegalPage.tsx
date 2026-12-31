import { Link, useLocation } from "react-router-dom";

export default function LegalPage() {
  const { pathname } = useLocation();
  const privacy = pathname === "/privacy";
  return (
    <main className="page form-page legal-page">
      <header className="form-heading"><h1>{privacy ? "개인정보 처리방침" : "이용약관"}</h1></header>
      <p>{privacy ? "TownPet은 회원의 이메일, 닉네임, 프로필과 작성한 글, 댓글, 사진을 저장합니다. 비밀번호는 원래 값을 알 수 없는 형태로 바꿔 저장합니다. 이메일은 로그인과 계정 확인에 쓰고, 알림 메일은 회원이 켰을 때만 보냅니다. 프로필에서 탈퇴하면 이메일, 비밀번호, 닉네임, 프로필을 바로 지우고, 작성한 글과 댓글은 글쓴이 이름 없이 남깁니다. 회원이 지운 글은 다른 회원에게 보이지 않으며, 신고를 처리할 때 운영자가 확인할 수 있도록 보관합니다. 검색한 단어는 누가 찾았는지 알 수 없게 30일 동안 보관하고, 어느 사이트에서 들어왔는지는 사이트 주소만 남깁니다." : "TownPet은 반려생활 정보를 나누는 커뮤니티입니다. 공개 콘텐츠와 신고 기능은 운영 정책에 따라 관리됩니다."}</p>
      <h2>{privacy ? "민감한 정보" : "서비스 이용"}</h2>
      <p>{privacy ? "주민등록번호와 전화번호는 입력받지 않습니다. 분실 동물을 목격한 정확한 위치는 그 분실 글을 올린 회원에게만 보여줍니다." : "다른 회원의 권리를 침해하거나 허위·불법 정보를 게시해서는 안 됩니다."}</p>
      <nav className="link-rows" aria-label="약관과 정책"><Link to={privacy ? "/terms" : "/privacy"}>{privacy ? "이용약관" : "개인정보 처리방침"}</Link></nav>
    </main>
  );
}
