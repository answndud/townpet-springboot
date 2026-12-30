import { useEffect, useState } from "react";
import { ApiError, publicationApi, type Comment, type CommentTarget } from "../../api/client";

export type PublicationCommentList = ReturnType<typeof usePublicationComments>;

/** Kept apart from the comment section, so that the page can load comments and the post together. */
export function usePublicationComments({ id, path, kind }: CommentTarget) {
  const [comments, setComments] = useState<Comment[]>([]);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    setComments([]);
    setNextCursor(null);
    setLoading(true);
    setError(null);
    publicationApi
      .comments({ id, path, kind }, controller.signal)
      .then((result) => {
        setComments(result.items);
        setNextCursor(result.nextCursor);
      })
      .catch((requestError: unknown) => {
        if (requestError instanceof DOMException && requestError.name === "AbortError") return;
        if (!(requestError instanceof ApiError && requestError.status === 404)) {
          setError("댓글을 불러오지 못했습니다.");
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [id, path, kind]);

  async function loadMore() {
    if (!nextCursor || loadingMore) return;
    setLoadingMore(true);
    setError(null);
    try {
      const result = await publicationApi.comments({ id, path, kind }, undefined, nextCursor);
      setComments((current) => {
        const known = new Set(current.map((item) => item.id));
        return [...current, ...result.items.filter((item) => !known.has(item.id))];
      });
      setNextCursor(result.nextCursor);
    } catch {
      setError("댓글을 더 불러오지 못했습니다.");
    } finally {
      setLoadingMore(false);
    }
  }

  return { comments, setComments, nextCursor, loading, loadingMore, loadMore, error, setError };
}
