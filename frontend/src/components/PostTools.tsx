import { useState } from "react";
import type { ContentKind } from "../api/client";
import { useAuth } from "../auth/AuthContext";
import ModeratorRemoveButton from "./ModeratorRemoveButton";
import { ReportForm } from "./ReportForm";

/** What a reader can do about someone else's post: a guest or member reports it, a moderator removes it. */
export default function PostTools({ kind, id, path, authorMemberId, onRemoved }: { kind: ContentKind; id: string; path: string; authorMemberId: string; onRemoved: () => void }) {
  const { member, status } = useAuth();
  const [reporting, setReporting] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  return (
    <>
      <div className="post-tools">
        {status === "anonymous" || (member?.role === "MEMBER" && member.id !== authorMemberId) ? <button type="button" onClick={() => setReporting((current) => !current)}>신고</button> : null}
        <ModeratorRemoveButton kind={kind} id={id} path={path} className="danger" onRemoved={onRemoved} />
      </div>
      {message ? <p className="action-notice" role="status">{message}</p> : null}
      {reporting ? <ReportForm heading={<h2>글 신고</h2>} targetType={kind} targetId={id} targetName="글" onMessage={setMessage} onClose={() => setReporting(false)} /> : null}
    </>
  );
}
