import {
  apiFetch, apiMutate, invalidateCachedGet, invalidateCachedGets,
  type AdminComment, type AdminMember, type AdminMemberDetail, type Breed, type ContentKind, type Dashboard, type MemberAction, type Neighborhood, type PolicyDraft,
} from "./client";

// Apart from the other calls, so that a visitor does not download what only moderators use.
const jsonHeaders = { "content-type": "application/json" };

export const adminMemberApi = {
  /** A POST, so that an email address stays out of the access log. */
  search(query: string, suspendedOnly: boolean, cursor: string | null, signal?: AbortSignal) { return apiMutate<{ items: AdminMember[]; nextCursor: string | null }>("/api/admin/members/search", { method: "POST", headers: jsonHeaders, body: JSON.stringify({ query, suspendedOnly, cursor }), signal }); },
  get(id: string, signal?: AbortSignal) { return apiFetch<AdminMemberDetail>(`/api/admin/members/${encodeURIComponent(id)}`, { signal }); },
};

export const adminModerationApi = {
  /** Erases a post with its photos and comments, or one comment; nothing brings it back. */
  async erase(kind: "PUBLICATION" | "COMMENT" | ContentKind, id: string, reason: string) {
    await apiMutate<void>("/api/admin/moderation/removals", { method: "POST", headers: jsonHeaders, body: JSON.stringify({ kind, id, reason }) });
    if (kind === "PUBLICATION") invalidateCachedGet(`publication:${id}`);
  },
  blockGuest(kind: "PUBLICATION" | "COMMENT", contentId: string) { return apiMutate<void>("/api/admin/guest-blocks", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ kind, contentId }) }); },
  reviewReport(id: string, status: "REVIEWED" | "REJECTED") { return apiMutate(`/api/admin/reports/${encodeURIComponent(id)}`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ status }) }); },
  async setPublicationVisibility(id: string, visible: boolean, reason: string) {
    const result = await apiMutate<{ id: string; lifecycle: string }>(`/api/admin/moderation/posts/${encodeURIComponent(id)}/visibility`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ visible, reason }) });
    invalidateCachedGet(`publication:${id}`);
    return result;
  },
  setContentVisibility(kind: ContentKind, id: string, visible: boolean, reason: string) {
    return apiMutate<{ kind: ContentKind; id: string; visible: boolean }>(`/api/admin/moderation/content/${kind}/${encodeURIComponent(id)}/visibility`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ visible, reason }) });
  },
  /** The server takes at most 100 reports at once, which is also as many as the queue shows. */
  reviewReports(ids: string[], status: "REVIEWED" | "REJECTED") { return apiMutate<{ updated: number; status: string }>("/api/reports/bulk", { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ ids, status }) }); },
  moderateComment(id: string, action: "DELETE" | "RESTORE", reason: string) { return apiMutate<AdminComment>(`/api/admin/comments/${encodeURIComponent(id)}/moderation`, { method: "POST", headers: jsonHeaders, body: JSON.stringify({ action, reason }) }); },
  async memberAction(action: MemberAction, memberId: string, reason: string, days?: number) {
    const result = await apiMutate<{ memberId: string; action: string; affectedPublications: number }>(`/api/admin/moderation/users/${action}`, { method: "POST", headers: jsonHeaders, body: JSON.stringify({ memberId, reason, days }) });
    invalidateCachedGets("publication:");
    return result;
  },
  mediaCleanup(dryRun: boolean) { return apiMutate<{ candidateCount: number; candidateBytes: number; deletedCount: number; observedAt: string }>(`/api/v1/operations/media/uploads/cleanup?dryRun=${dryRun}`, { method: "POST" }); },
};

export const adminPolicyApi = {
  get(key: string, signal?: AbortSignal) { return apiFetch<PolicyDraft>(`/api/admin/policies?key=${encodeURIComponent(key)}`, { signal }); },
  update(input: { key: string; title: string; body: string }) { return apiMutate<PolicyDraft>("/api/admin/policies", { method: "PUT", headers: jsonHeaders, body: JSON.stringify(input) }); },
  publish(key: string) { return apiMutate<PolicyDraft>(`/api/admin/policies/${encodeURIComponent(key)}/publish`, { method: "POST" }); },
};

export const dashboardApi = { get(signal?: AbortSignal) { return apiFetch<Dashboard>("/api/admin/dashboard", { signal }); } };

export const catalogAdminApi = {
  breeds(signal?: AbortSignal) { return apiFetch<Breed[]>("/api/admin/breeds", { signal }); },
  neighborhoods(signal?: AbortSignal) { return apiFetch<Neighborhood[]>("/api/v1/catalog/neighborhoods", { signal }); },
  /** A path that names an existing item changes it; the list's own path adds one. */
  save(path: string, existing: boolean, input: object) { return apiMutate<unknown>(`/api/admin/${path}`, { method: existing ? "PUT" : "POST", headers: jsonHeaders, body: JSON.stringify(input) }); },
};
