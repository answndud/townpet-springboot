import { useEffect, useState } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { ApiError, mediaApi, publicationApi, type PostTarget, type PublicationAttachment } from "../api/client";
import { useAbortableRequest } from "../hooks/useAbortableRequest";
import { EDIT_CLOSED } from "../utils/editWindow";
import { withoutPhotoMetadata } from "../utils/image";

const LIMIT = 5;
const NONE: PublicationAttachment[] = [];

const MAX_BYTES = 10 * 1024 * 1024;
const IMAGE_TYPES = ["image/jpeg", "image/png", "image/gif"];

export class PhotoError extends Error {}

const ready = new WeakMap<File, Promise<File>>();

/** The file as it will be sent. Its size counts after shrinking, because phone photos are larger. */
function prepare(original: File): Promise<File> {
  let prepared = ready.get(original);
  if (!prepared) {
    prepared = withoutPhotoMetadata(original).catch(() => { throw new PhotoError(`‘${original.name}’은(는) 열 수 없는 사진입니다. 다른 파일을 골라 주세요.`); }).then((file) => {
      if (file.size > MAX_BYTES) throw new PhotoError(`‘${original.name}’은(는) 10MB를 넘어 올릴 수 없습니다.`);
      return file;
    });
    ready.set(original, prepared);
  }
  return prepared;
}

function uploadError(error: unknown): string {
  if (error instanceof PhotoError) return error.message;
  const code = error instanceof ApiError ? error.problem.code : null;
  if (code === "MEDIA_DAILY_LIMIT") return "하루에 올릴 수 있는 50장을 모두 올렸습니다. 매일 오전 9시부터 다시 올릴 수 있습니다.";
  if (code === "MEDIA_STORAGE_LIMIT") return "회원 한 명이 올릴 수 있는 100MB를 넘었습니다. 전에 쓴 글에서 사진을 빼거나 글을 지우면 다시 올릴 수 있습니다.";
  if (code === "EDIT_WINDOW_CLOSED") return EDIT_CLOSED;
  return "사진을 저장하지 못했습니다.";
}

async function upload(original: File, target: PostTarget) {
  const file = await prepare(original);
  const digest = await crypto.subtle.digest("SHA-256", await file.arrayBuffer());
  const checksum = Array.from(new Uint8Array(digest), (item) => item.toString(16).padStart(2, "0")).join("");
  const asset = await mediaApi.create({ checksumSha256: checksum, contentType: file.type, byteSize: file.size });
  await mediaApi.uploadPresigned(asset, file);
  await mediaApi.finalize(asset.id, checksum);
  await mediaApi.attach(asset.id, target);
}

/** Photos of a new post that could not be sent, on their way to its edit form. */
let left: { id: string; files: File[] } | null = null;

/** The photos chosen in a form. They are sent by save(), because a new post has no id before. */
export function usePhotos(target?: PostTarget) {
  const navigate = useNavigate();
  const location = useLocation();
  const id = target?.id;
  const kind = target?.kind;
  const { data, error, retry } = useAbortableRequest<PublicationAttachment[]>((signal) => id ? publicationApi.attachments({ id, kind }, signal) : Promise.resolve(NONE), [id, kind]);
  const [files, setFiles] = useState<File[]>(() => left && left.id === id ? left.files : []);
  useEffect(() => { left = null; }, []);
  const [removed, setRemoved] = useState<string[]>([]);
  const saved = (data ?? NONE).filter((item) => !removed.includes(item.id));

  /** What was done before a failure is not done again by the next try. */
  async function save(post: PostTarget) {
    const waiting = [...files];
    try {
      for (const assetId of removed) {
        if (data?.some((item) => item.id === assetId)) await mediaApi.remove(assetId);
      }
      for (const file of files) {
        await upload(file, post);
        waiting.shift();
        setFiles((current) => current.filter((item) => item !== file));
      }
    } catch (error) {
      if (id) retry(); else left = { id: post.id, files: waiting };
      throw new PhotoError(uploadError(error));
    }
  }

  /** Opens a new post once its photos are sent, or its edit form when that failed. */
  async function finish(post: PostTarget, path: string) {
    try {
      await save(post);
      navigate(path, { replace: true });
    } catch (error) {
      navigate(`${path}/edit`, { replace: true, state: { photosFailed: uploadError(error) } });
    }
  }

  const photosFailed = (location.state as { photosFailed?: string } | null)?.photosFailed;
  return { files, setFiles, saved, remove: (assetId: string) => setRemoved((current) => [...current, assetId]), failed: error ? "올린 사진을 불러오지 못했습니다." : photosFailed ? `글은 등록했지만 사진을 모두 올리지 못했습니다. 남은 사진은 아래에 있으니 저장을 누르면 다시 올립니다. ${photosFailed}` : null, save, finish };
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

export default function PhotoField({ photos, documents = false, removeOnly = false }: { photos: ReturnType<typeof usePhotos>; documents?: boolean; removeOnly?: boolean }) {
  const [dragging, setDragging] = useState(false);
  const [messages, setMessages] = useState<string[]>([]);
  const { files, setFiles, saved, remove, failed } = photos;
  const what = documents ? "사진이나 PDF" : "사진";

  function add(chosen: File[]) {
    const room = LIMIT - saved.length - files.length;
    const allowed = chosen.filter((file) => IMAGE_TYPES.includes(file.type) || (documents && file.type === "application/pdf"));
    const taken = allowed.slice(0, Math.max(0, room));
    setMessages([
      ...chosen.filter((file) => !allowed.includes(file)).map((file) => `‘${file.name}’은(는) 올릴 수 없는 형식입니다. JPEG, PNG, GIF${documents ? ", PDF" : ""}만 됩니다.`),
      ...(allowed.length > taken.length ? [`${what}은 ${LIMIT}개까지 올릴 수 있습니다.`] : []),
    ]);
    setFiles((current) => [...current, ...taken]);
    for (const file of taken) {
      prepare(file).catch((error: PhotoError) => {
        setFiles((current) => current.filter((item) => item !== file));
        setMessages((current) => [...current, error.message]);
      });
    }
  }

  const count = saved.length + files.length;
  const list = [
    ...saved.map((item, index) => ({ key: item.id, name: `올린 사진 ${index + 1}`, view: item.contentType.startsWith("image/") ? <img src={item.url} alt={`올린 사진 ${index + 1}`} /> : <span>PDF</span>, drop: () => remove(item.id) })),
    ...files.map((file, index) => ({ key: `${file.name}-${index}`, name: file.name, view: <Preview file={file} />, drop: () => setFiles((current) => current.filter((item) => item !== file)) })),
  ];
  return (
    <div className={dragging ? "photo-field dragging" : "photo-field"}
      onDragOver={(event) => { if (removeOnly || !event.dataTransfer.types.includes("Files")) return; event.preventDefault(); setDragging(true); }}
      onDragLeave={(event) => { if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setDragging(false); }}
      onDrop={(event) => { if (removeOnly || !event.dataTransfer.files.length) return; event.preventDefault(); setDragging(false); add([...event.dataTransfer.files]); }}>
      {removeOnly ? null : <p className="field-title">{what} (선택)<span>{count}/{LIMIT}</span></p>}
      <ul className="photo-list" aria-label={removeOnly ? "올린 사진" : "올릴 사진"}>
        {list.map(({ key, name, view, drop }) => <li key={key}>{view}<button type="button" aria-label={`${name} 빼기`} title="빼기" onClick={drop}>×</button></li>)}
        {removeOnly || count >= LIMIT ? null : <li><label className="photo-add"><input className="visually-hidden" type="file" multiple aria-label={`${what} 추가`} accept={`image/jpeg,image/png,image/gif${documents ? ",application/pdf" : ""}`} onChange={(event) => { add([...(event.target.files ?? [])]); event.target.value = ""; }} /><span aria-hidden="true">추가</span></label></li>}
      </ul>
      {removeOnly ? null : <p className="field-help">파일을 끌어다 놓아도 됩니다. 하나에 10MB까지, 첫 사진이 목록에 보입니다. 촬영 위치는 지워집니다.</p>}
      {messages.length ? <div className="form-error" role="alert">{messages.map((message) => <p key={message}>{message}</p>)}</div> : null}
      {failed ? <p className="form-error" role="alert">{failed}</p> : null}
    </div>
  );
}
