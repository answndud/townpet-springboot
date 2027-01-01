import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { publicationApi, type PostTarget, type PublicationAttachment } from "../../../api/client";
import { useAbortableRequest } from "../../../hooks/useAbortableRequest";

function fileSize(bytes: number) {
  return bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(1)}MB` : `${Math.ceil(bytes / 1024)}KB`;
}

/** `removeHref` is for the author of a post too old to edit, who can still take its photos off. */
export function PublicationAttachments({ id, kind, removeHref }: PostTarget & { removeHref?: string }) {
  const { data, error } = useAbortableRequest<PublicationAttachment[]>((signal) => publicationApi.attachments({ id, kind }, signal), [id, kind]);
  const [open, setOpen] = useState<number | null>(null);
  if (error) return <p className="post-attachments" role="status">첨부 파일을 불러오지 못했습니다.</p>;
  if (!data?.length) return null;
  const shown = open === null ? undefined : data[open];
  return <>
    <ul className="post-attachments" aria-label="첨부 파일">
      {data.map((attachment, index) => (
        <li key={attachment.id}>
          {attachment.contentType.startsWith("image/")
            ? <button type="button" aria-label={`첨부 이미지 ${index + 1} 크게 보기`} onClick={() => setOpen(index)}><img src={attachment.url} alt={`첨부 이미지 ${index + 1}`} /></button>
            : <a href={attachment.url} target="_blank" rel="noreferrer">첨부 PDF {index + 1} ({fileSize(attachment.byteSize)})</a>}
        </li>
      ))}
    </ul>
    {removeHref ? <div className="post-tools"><Link to={removeHref}>사진 빼기</Link></div> : null}
    {shown ? <PhotoViewer url={shown.url} label={`첨부 이미지 ${open! + 1}`} onClose={() => setOpen(null)} /> : null}
  </>;
}

/** The whole screen for one photo. A click anywhere or the Esc key closes it. */
function PhotoViewer({ url, label, onClose }: { url: string; label: string; onClose: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => { dialog.current?.showModal(); }, []);
  return (
    <dialog ref={dialog} className="photo-viewer" aria-label={label} onClose={onClose} onClick={() => dialog.current?.close()}>
      <button type="button" className="button button-soft">닫기</button>
      <img src={url} alt={label} />
    </dialog>
  );
}
