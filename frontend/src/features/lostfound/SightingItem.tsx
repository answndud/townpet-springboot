import { useEffect, useRef, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import { lostFoundApi, type LostFoundAlert, type LostFoundSighting } from "../../api/client";
import { useAuth } from "../../auth/AuthContext";
import ModeratorRemoveButton from "../../components/ModeratorRemoveButton";
import { ReportForm } from "../../components/ReportForm";
import { formatDateTimeLong } from "../../utils/date";
import SightingForm from "./SightingForm";
import { approximateArea } from "./regions";

/** The reporter edits or removes it, others report it, a moderator takes it down. */
export default function SightingItem({ alert, sighting, onChanged }: { alert: LostFoundAlert; sighting: LostFoundSighting; onChanged: () => void }) {
  const { member, status } = useAuth();
  const { hash } = useLocation();
  const [open, setOpen] = useState<"edit" | "report" | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const row = useRef<HTMLLIElement>(null);
  const anchor = `sighting-${sighting.id}`;
  const mine = member?.role === "MEMBER" && member.id === sighting.reporterMemberId;
  const toggle = (next: "edit" | "report") => { setMessage(null); setOpen((current) => current === next ? null : next); };
  useEffect(() => { if (hash === `#${anchor}`) row.current?.scrollIntoView?.(); }, [anchor, hash]);

  async function remove() {
    if (deleting || !window.confirm("이 제보를 삭제할까요? 되돌릴 수 없습니다.")) return;
    setDeleting(true);
    try {
      await lostFoundApi.deleteSighting(sighting.id);
      onChanged();
    } catch {
      setMessage("제보를 삭제하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setDeleting(false);
    }
  }

  return (
    <li id={anchor} ref={row}>
      <p className="comment-meta">
        <strong>{approximateArea(sighting.approximateLocation)}</strong><span>{sighting.reporterNickname ?? "회원"}</span>
        <time dateTime={sighting.seenAt}>{formatDateTimeLong(sighting.seenAt)}</time>
        {member?.role === "MEMBER" && member.id === alert.reporterMemberId ? <Link to={`/lost-found/sightings/${sighting.id}/exact`}>정확 위치 보기</Link> : null}
        {mine && alert.status === "ACTIVE" ? <button className="comment-action" type="button" aria-expanded={open === "edit"} onClick={() => toggle("edit")}>수정</button> : null}
        {mine ? <button className="comment-action comment-action-danger" type="button" disabled={deleting} onClick={() => void remove()}>삭제</button> : null}
        {status === "anonymous" || (member?.role === "MEMBER" && !mine) ? <button className="comment-action" type="button" aria-expanded={open === "report"} onClick={() => toggle("report")}>신고</button> : null}
        <ModeratorRemoveButton kind="SIGHTING" id={sighting.id} path={`/lost-found/${alert.id}`} className="comment-action comment-action-danger" onRemoved={onChanged} />
      </p>
      <p>{sighting.description}</p>
      {message ? <p className="action-notice" role="status">{message}</p> : null}
      {open === "report" ? <ReportForm heading={<h3>목격 제보 신고</h3>} targetType="SIGHTING" targetId={sighting.id} targetName="제보" onMessage={setMessage} onClose={() => setOpen(null)} /> : null}
      {open === "edit" ? <div className="form-box"><SightingForm alert={alert} item={sighting} onSubmitted={() => { setOpen(null); onChanged(); }} /></div> : null}
    </li>
  );
}
