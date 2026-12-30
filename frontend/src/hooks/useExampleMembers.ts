import { exampleMemberApi } from "../api/client";
import { useAbortableRequest } from "./useAbortableRequest";

/** The accounts whose posts are only examples. Empty until loaded, and when it cannot be loaded: the server refuses applications anyway. */
export function useExampleMembers(): ReadonlySet<string | null> {
  const { data } = useAbortableRequest((signal) => exampleMemberApi.ids(signal), []);
  return new Set(Array.isArray(data?.ids) ? data.ids : []);
}
