import { Link } from "react-router-dom";

/** The writer of a post, linked to the profile unless the member has left. */
export default function AuthorName({ id, nickname = "회원" }: { id: string; nickname?: string | null }) {
  const name = <strong>{nickname}</strong>;
  return nickname === "탈퇴한 회원" ? name : <Link to={`/members/${id}`}>{name}</Link>;
}
