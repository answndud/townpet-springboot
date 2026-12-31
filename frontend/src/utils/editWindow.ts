const LENGTH = 7 * 24 * 60 * 60 * 1000;

export const EDIT_CLOSED = "쓴 지 7일이 지나 고칠 수 없습니다. 삭제는 할 수 있습니다.";
export const EDIT_LIMIT = "올린 뒤 7일이 지나면 고칠 수 없습니다. 삭제는 언제든 할 수 있습니다.";

/** Whether a post or a comment may still be changed. The server decides; this only hides a button that would fail. */
export function canStillEdit(createdAt: string) {
  return Date.now() < Date.parse(createdAt) + LENGTH;
}
