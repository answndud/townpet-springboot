import { type ReactNode, useState } from "react";
import { Link } from "react-router-dom";
import type { ContentKind } from "../api/client";
import { useAuth } from "../auth/AuthContext";
import ModeratorRemoveButton from "./ModeratorRemoveButton";
import OwnPostDeleteButton from "./OwnPostDeleteButton";
import { ReportForm } from "./ReportForm";

/** The author edits and deletes the post, a guest or another member reports it, a moderator removes it. */
export default function PostTools({ kind, id, path, authorMemberId, editable = false, onRemoved, children }: { kind: ContentKind; id: string; path: string; authorMemberId: string; editable?: boolean; onRemoved: () => void; children?: ReactNode }) {
  const { member, status } = useAuth();
  const [reporting, setReporting] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  return (
    <>
      <div className="post-tools">
        {editable && member?.role === "MEMBER" && member.id === authorMemberId ? <Link to={`${path}/edit`}>수정</Link> : null}
        <OwnPostDeleteButton kind={kind} id={id} path={path} authorMemberId={authorMemberId} onRemoved={onRemoved} onError={setError} />
        {children}
        {status === "anonymous" || (member?.role === "MEMBER" && member.id !== authorMemberId) ? <button type="button" onClick={() => setReporting((current) => !current)}>신고</button> : null}
        <ModeratorRemoveButton kind={kind} id={id} path={path} className="danger" onRemoved={onRemoved} />
      </div>
      {error ? <p className="form-error" role="alert">{error}</p> : null}
      {message ? <p className="action-notice" role="status">{message}</p> : null}
      {reporting ? <ReportForm heading={<h2>글 신고</h2>} targetType={kind} targetId={id} targetName="글" onMessage={setMessage} onClose={() => setReporting(false)} /> : null}
    </>
  );
}
