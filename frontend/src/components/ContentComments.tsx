import type { CommentTarget } from "../api/client";
import { PublicationComments } from "../features/publication/components/PublicationComments";
import { usePublicationComments } from "../features/publication/usePublicationComments";

/** Questions and answers under a listing, an adoption, a gathering and so on. */
export default function ContentComments({ kind, id, path, authorId }: Required<CommentTarget>) {
  const target = { kind, id, path, authorId };
  return <PublicationComments target={target} list={usePublicationComments(target)} />;
}
