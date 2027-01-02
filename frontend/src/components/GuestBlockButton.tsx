import { useState } from "react";
import { adminModerationApi } from "../api/admin";
import { ApiError } from "../api/client";

/** Stops whoever wrote this as a guest from writing again for a while. */
export default function GuestBlockButton({ kind, id, name, className = "button button-soft", onResult }: { kind: "PUBLICATION" | "COMMENT"; id: string; name?: string; className?: string; onResult: (notice: string | null, error: string | null) => void }) {
  const [state, setState] = useState<"idle" | "pending" | "done">("idle");

  async function block() {
    if (state !== "idle" || !window.confirm("이 비회원이 7일 동안 글과 댓글을 쓰지 못하게 막을까요? 같은 와이파이나 통신사 주소를 쓰는 다른 비회원도 함께 막힐 수 있습니다.")) return;
    setState("pending"); onResult(null, null);
    try {
      await adminModerationApi.blockGuest(kind, id);
      setState("done");
      onResult("7일 동안 막았습니다. 글쓰기 제한에서 풀 수 있습니다. 이미 올라온 글은 그대로 있습니다.", null);
    } catch (error) {
      setState("idle");
      onResult(null, error instanceof ApiError && error.problem.code === "SENDER_UNKNOWN" ? "어디에서 썼는지 기록이 없어 막을 수 없습니다. 기록은 쓴 날부터 30일 동안만 남습니다." : "비회원을 막지 못했습니다. 잠시 후 다시 시도해 주세요.");
    }
  }

  return <button className={className} type="button" aria-label={name ? `${name} 쓴 비회원 막기` : undefined} disabled={state !== "idle"} onClick={() => void block()}>{state === "done" ? "막음" : state === "pending" ? "처리 중..." : name ? "막기" : "비회원 막기"}</button>;
}
