import { useEffect, useState } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { mediaApi, publicationApi, type PostTarget, type PublicationAttachment } from "../api/client";
import { useAbortableRequest } from "../hooks/useAbortableRequest";
import { withoutPhotoMetadata } from "../utils/image";

const LIMIT = 5;
const NONE: PublicationAttachment[] = [];

async function upload(original: File, target: PostTarget) {
  const file = await withoutPhotoMetadata(original);
  const digest = await crypto.subtle.digest("SHA-256", await file.arrayBuffer());
  const checksum = Array.from(new Uint8Array(digest), (item) => item.toString(16).padStart(2, "0")).join("");
  const asset = await mediaApi.create({ checksumSha256: checksum, contentType: file.type, byteSize: file.size });
  await mediaApi.uploadPresigned(asset, file);
  await mediaApi.finalize(asset.id, checksum);
  await mediaApi.attach(asset.id, target);
}

export class PhotoError extends Error {}

/** The photos chosen in a form. They are sent by save(), because a new post has no id before. */
export function usePhotos(target?: PostTarget) {
  const navigate = useNavigate();
  const location = useLocation();
  const id = target?.id;
  const kind = target?.kind;
  const { data, error, retry } = useAbortableRequest<PublicationAttachment[]>((signal) => id ? publicationApi.attachments({ id, kind }, signal) : Promise.resolve(NONE), [id, kind]);
  const [files, setFiles] = useState<File[]>([]);
  const [removed, setRemoved] = useState<string[]>([]);
  const saved = (data ?? NONE).filter((item) => !removed.includes(item.id));

  /** What was done before a failure is not done again by the next try. */
  async function save(post: PostTarget) {
    try {
      for (const assetId of removed) {
        if (data?.some((item) => item.id === assetId)) await mediaApi.remove(assetId);
      }
      for (const file of files) {
        await upload(file, post);
        setFiles((current) => current.filter((item) => item !== file));
      }
    } catch {
      if (id) retry();
      throw new PhotoError("사진을 저장하지 못했습니다. 다시 저장해 주세요.");
    }
  }

  /** Opens a new post once its photos are sent, or its edit form when that failed. */
  async function finish(post: PostTarget, path: string) {
    try {
      await save(post);
      navigate(path);
    } catch {
      navigate(`${path}/edit`, { replace: true, state: { photosFailed: true } });
    }
  }

  return { files, setFiles, saved, remove: (assetId: string) => setRemoved((current) => [...current, assetId]), failed: error ? "올린 사진을 불러오지 못했습니다." : (location.state as { photosFailed?: boolean } | null)?.photosFailed ? "글은 등록했지만 사진을 모두 올리지 못했습니다. 빠진 사진을 다시 올려 주세요." : null, save, finish };
}

function Preview({ file }: { file: File }) {
  const [url, setUrl] = useState<string>();
  useEffect(() => {
    const created = URL.createObjectURL(file);
    setUrl(created);
    return () => URL.revokeObjectURL(created);
  }, [file]);
  return file.type.startsWith("image/") ? <img src={url} alt="" /> : <span>PDF</span>;
}

export default function PhotoField({ photos, documents = false }: { photos: ReturnType<typeof usePhotos>; documents?: boolean }) {
  const [message, setMessage] = useState<string | null>(null);
  const { files, setFiles, saved, remove, failed } = photos;
  const what = documents ? "사진이나 PDF" : "사진";

  function add(chosen: File[]) {
    const room = LIMIT - saved.length - files.length;
    setMessage(chosen.length > room ? `${what}은 ${LIMIT}개까지 올릴 수 있습니다.` : null);
    setFiles((current) => [...current, ...chosen.slice(0, Math.max(0, room))]);
  }

  return (
    <div className="photo-field">
      <label>{what} (선택)<input type="file" multiple accept={`image/jpeg,image/png,image/gif${documents ? ",application/pdf" : ""}`} disabled={saved.length + files.length >= LIMIT} onChange={(event) => { add([...(event.target.files ?? [])]); event.target.value = ""; }} /></label>
      <span className="field-help">{LIMIT}개까지, 하나에 10MB까지 올릴 수 있습니다. 첫 사진이 목록에 보입니다. 촬영 위치는 지워집니다.</span>
      {message ? <p className="field-help" role="status">{message}</p> : null}
      {failed ? <p className="form-error" role="alert">{failed}</p> : null}
      {saved.length + files.length ? (
        <ul className="photo-list" aria-label="올릴 사진">
          {saved.map((item, index) => <li key={item.id}>{item.contentType.startsWith("image/") ? <img src={item.url} alt={`올린 사진 ${index + 1}`} /> : <span>PDF</span>}<button className="comment-action comment-action-danger" type="button" aria-label={`올린 사진 ${index + 1} 빼기`} onClick={() => remove(item.id)}>빼기</button></li>)}
          {files.map((file, index) => <li key={`${file.name}-${index}`}><Preview file={file} /><button className="comment-action comment-action-danger" type="button" aria-label={`${file.name} 빼기`} onClick={() => setFiles((current) => current.filter((item) => item !== file))}>빼기</button></li>)}
        </ul>
      ) : null}
    </div>
  );
}
