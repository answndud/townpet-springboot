import { publicationApi, type PublicationAttachment } from "../../../api/client";
import { useAbortableRequest } from "../../../hooks/useAbortableRequest";

function fileSize(bytes: number) {
  return bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(1)}MB` : `${Math.ceil(bytes / 1024)}KB`;
}

export function PublicationAttachments({ publicationId }: { publicationId: string }) {
  const { data, error } = useAbortableRequest<PublicationAttachment[]>((signal) => publicationApi.attachments(publicationId, signal), [publicationId]);
  if (error) return <p className="post-attachments" role="status">첨부 파일을 불러오지 못했습니다.</p>;
  if (!data?.length) return null;
  return (
    <ul className="post-attachments" aria-label="첨부 파일">
      {data.map((attachment, index) => (
        <li key={attachment.id}>
          {attachment.contentType.startsWith("image/")
            ? <img src={attachment.url} alt={`첨부 이미지 ${index + 1}`} />
            : <a href={attachment.url} target="_blank" rel="noreferrer">첨부 PDF {index + 1} ({fileSize(attachment.byteSize)})</a>}
        </li>
      ))}
    </ul>
  );
}
