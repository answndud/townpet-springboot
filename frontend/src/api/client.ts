import { clearDrafts } from "../utils/draft";
import { recordApiTiming } from "../utils/performance";

export type ProblemDetail = {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  code?: string;
  traceId?: string;
  fieldErrors?: Array<{ field: string; message: string }>;
  suspendedUntil?: string;
  suspensionReason?: string;
  taken?: number;
};

export type Session = {
  memberId: string;
  expiresAt: string;
  role: "MEMBER" | "MODERATOR";
  mfaRequired: boolean;
  mfaEnrolled: boolean;
};

export type Neighborhood = {
  id: string;
  slug: string;
  name: string;
};
export type Breed = { code: string; species: "DOG" | "CAT" | "OTHER"; name: string; description: string };

export type Pet = {
  id: string;
  name: string;
  species: string;
};

export type Member = {
  id: string;
  nickname: string;
  role: "MEMBER" | "MODERATOR";
  bio: string | null;
  neighborhoodId: string | null;
  pets: Pet[];
  showPublicPosts: boolean;
  showPublicComments: boolean;
  showPublicPets: boolean;
  showPublicReactions: boolean;
};

export type PublicMember = Omit<Member, "role">;
export type PublicMemberPublication = { id: string; title: string; body: string; createdAt: string; updatedAt: string };
export type PublicMemberComment = { id: string; path: string; body: string; createdAt: string; version: number };
export type PublicMemberReaction = { publicationId: string; title: string; type: string; createdAt: string };

export type OnboardingInput = {
  bio: string;
  neighborhoodId: string | null;
  pets: Array<{ name: string; species: string }>;
};

export type LostFoundAlertKind = "LOST" | "FOUND";
/** One of the animal boards; OTHER only on a post from before they were used here. */
export type LostAnimalKind = "DOG" | "CAT" | "BIRD" | "PARROT" | "TURTLE" | "LIZARD" | "SNAKE" | "AMPHIBIAN" | "REPTILE" | "SMALL_ANIMAL" | "AQUARIUM_FISH" | "ARTHROPOD_INSECT" | "OTHER";
export type LostFoundAlertStatus = "ACTIVE" | "RESOLVED" | "CLOSED";
export type LostFoundLocation = { latitude: number; longitude: number };
/** An edit without any of these keeps the place. */
export type LostFoundPlace = { neighborhoodId?: string; latitude?: number; longitude?: number };
export type LostFoundAlert = {
  id: string;
  reporterMemberId: string;
  reporterNickname?: string | null;
  kind: LostFoundAlertKind;
  animalKind?: LostAnimalKind;
  status: LostFoundAlertStatus;
  title: string;
  description: string;
  lastSeenAt: string;
  /** Null when only a neighborhood was named. */
  approximateLocation: LostFoundLocation | null;
  neighborhoodId?: string | null;
  neighborhoodName?: string | null;
  resolutionOutcome: string | null;
  closeReason: string | null;
  createdAt: string;
  updatedAt: string;
  version: number;
  imageUrl?: string | null;
};
export type LostFoundSighting = {
  id: string;
  alertId: string;
  reporterMemberId: string;
  reporterNickname?: string | null;
  seenAt: string;
  description: string;
  /** Null when only a neighborhood was named. */
  approximateLocation: LostFoundLocation | null;
  neighborhoodId?: string | null;
  neighborhoodName?: string | null;
  createdAt: string;
  version: number;
  /** Told only to the author of the post, and never with the place itself. */
  exactLocationAvailable?: boolean;
};

/** How the characters of a body from `start` up to `end` look. */
export type BodyStyle = {
  start: number;
  end: number;
  bold?: boolean;
  italic?: boolean;
  underline?: boolean;
  strike?: boolean;
  color?: "RED" | "ORANGE" | "GREEN" | "BLUE" | "PURPLE" | "GRAY" | null;
  size?: "SMALL" | "LARGE" | "XLARGE" | null;
};

export type Publication = {
  id: string;
  type: "FREE_BOARD" | "QA_QUESTION" | "PET_SHOWCASE" | "PRODUCT_REVIEW" | "FOOD_REVIEW" | "PLACE_REVIEW" | "GROOMING_REVIEW";
  title: string;
  body: string;
  bodyStyles?: BodyStyle[];
  authorId: string | null;
  authorNickname?: string | null;
  animalInterestCode?: string | null;
  animalCommunityCodes?: string[];
  lifecycle: "ACTIVE" | "DELETED";
  createdAt: string;
  updatedAt: string;
  version: number;
};

export type FeedItem = {
  id: string;
  kind: string;
  type: string;
  title: string;
  body: string;
  authorId: string | null;
  authorNickname?: string | null;
  neighborhoodId: string | null;
  animalInterestCode?: string | null;
  animalCode?: string | null;
  status: string;
  lifecycle: string;
  createdAt: string;
  updatedAt: string;
  version: number;
  href: string;
  recommendationCount?: number | null;
  commentCount?: number | null;
  viewCount?: number | null;
  imageUrl?: string | null;
};

export type Comment = {
  id: string;
  publicationId: string | null;
  authorId: string | null;
  authorNickname?: string | null;
  authorType: "MEMBER" | "GUEST";
  parentCommentId: string | null;
  body: string;
  lifecycle: "ACTIVE" | "DELETED";
  createdAt: string;
  updatedAt: string;
  version: number;
  /** Missing in what the server answers to a guest who writes or edits. */
  likeCount?: number;
  liked?: boolean;
};

export type Reaction = {
  active: boolean;
  count: number;
};

export type Bookmark = {
  active: boolean;
};
export type PublicationStats = { viewCount: number };
export type PublicationAttachment = { id: string; contentType: string; byteSize: number; url: string };
export type MediaUpload = { id: string; uploadUrl: string; uploadFields: Record<string, string>; objectKey: string; checksumSha256: string; contentType: string; byteSize: number; status: string; publicationId: string | null; expiresAt: string; version: number };
export type CareRequest = { id: string; neighborhoodId?: string | null; neighborhoodName?: string | null; requesterMemberId: string; title: string; description: string; location: string; startsAt: string; endsAt: string; rewardHint: string | null; status: "OPEN" | "MATCHED" | "CANCELLED" | "EXPIRED"; createdAt: string; updatedAt: string; version: number; authorNickname?: string };
export type CareApplication = { id: string; requestId: string; applicantMemberId: string; applicantNickname: string; message: string; status: "PENDING" | "ACCEPTED" | "DECLINED" | "WITHDRAWN"; createdAt: string; updatedAt: string; version: number };
export type CareAssignment = { id: string; requestId: string; caregiverMemberId: string; status: "MATCHED" | "IN_PROGRESS" | "COMPLETED" | "CANCELLED_BY_REQUESTER" | "CANCELLED_BY_CAREGIVER" | "ABORTED"; createdAt: string; updatedAt: string; version: number };
export type VolunteerOpportunity = { id: string; publisherMemberId: string; title: string; description: string; organization: string; location: string; startsAt: string; capacity: number; status: string; createdAt: string; updatedAt: string; version: number; authorNickname?: string };
export type HospitalReview = { id: string; authorMemberId: string; hospitalName: string; address: string; rating: number; body: string; createdAt: string; updatedAt: string; version: number; authorNickname?: string };

export type Relationship = {
  following: boolean;
  blocking: boolean;
};

export type LocalResourceKind = "LOCAL_GUIDE" | "WELFARE" | "CARE";
export type LocalResource = {
  id: string;
  kind: LocalResourceKind;
  title: string;
  summary: string;
  content: string;
  sourceName: string;
  sourceUrl: string | null;
  updatedAt: string;
};
export type Gathering = { id: string; hostMemberId: string; title: string; description: string; location: string; startsAt: string; neighborhoodId?: string | null; neighborhoodName?: string | null; capacity: number; participantCount: number; status: "ACTIVE" | "CANCELLED"; joined: boolean; version: number; authorNickname?: string };
export type AdoptionListing = { id: string; publisherMemberId: string; neighborhoodId: string | null; title: string; description: string; species: string; breed: string | null; status: string; createdAt: string; updatedAt: string; version: number; authorNickname?: string };
export type TrustReportReason = "SPAM" | "ABUSE" | "PRIVACY" | "ILLEGAL" | "OTHER";
export type Notification = { id: string; type: string; title: string; body: string; targetPath: string | null; readAt: string | null; createdAt: string };
export type PublishedPolicy = { title: string; body: string; version: number; publishedAt: string | null };
/** What moderators edit. "published" says whether readers see this very text. */
export type PolicyDraft = { key: string; title: string; body: string; updatedAt: string; publishedAt: string | null; published: boolean };

export type CreatePublicationInput = {
  title: string;
  body: string;
  bodyStyles?: BodyStyle[];
  type?: Publication["type"];
  animalInterestCode?: string | null;
  animalCommunityCodes?: string[];
};

export type EditPublicationInput = CreatePublicationInput & {
  version: number;
};

/** A post of any kind; no kind means a publication. */
export type PostTarget = { id: string; kind?: ContentKind };
/** `authorId` is the member who wrote the post, whose comments are marked. */
export type CommentTarget = PostTarget & { path: string; authorId?: string | null };

const postUrl = ({ id, kind }: PostTarget) => `/api/v1/${kind ? `contents/${kind}` : "publications"}/${encodeURIComponent(id)}`;

const commentsUrl = (target: CommentTarget) => `${postUrl(target)}/comments`;
const guestCommentsUrl = ({ id, kind }: CommentTarget) => `/api/guest/${kind ? `contents/${kind}` : "posts"}/${encodeURIComponent(id)}/comments`;

export type CreateCommentInput = {
  body: string;
  parentCommentId?: string;
};

export type FeedPage = {
  items: FeedItem[];
  page: {
    nextCursor: string | null;
    hasNext: boolean;
  };
};

type FeedPageResponse = {
  items?: FeedItem[];
  nextCursor?: string | null;
  hasNext?: boolean;
  page?: {
    nextCursor?: string | null;
    hasNext?: boolean;
  };
};

export function normalizeFeedPage(response: FeedPageResponse | null | undefined): FeedPage {
  const page = response?.page ?? {};
  const hasNext = (page.hasNext ?? response?.hasNext) === true;
  return {
    items: Array.isArray(response?.items) ? response.items : [],
    page: {
      nextCursor: page.nextCursor ?? response?.nextCursor ?? null,
      hasNext,
    },
  };
}

export type PopularFeedItem = {
  id: string;
  type: string;
  animalInterestCode?: string | null;
  commentCount?: number;
  title: string;
  body: string;
  createdAt: string;
  recommendationCount: number;
  rank: number;
};

export type PopularFeedPage = {
  items: PopularFeedItem[];
  page: { nextCursor: string | null; hasNext: boolean };
};

type PopularFeedPageResponse = FeedPageResponse & { items?: PopularFeedItem[] };

function normalizePopularFeedPage(response: PopularFeedPageResponse | null | undefined): PopularFeedPage {
  const normalized = normalizeFeedPage(response);
  return { items: normalized.items as unknown as PopularFeedItem[], page: normalized.page };
}

export type CommunityFeedPage = FeedPage & {
  animalCode: string;
  board: string;
};

export type MarketplaceListingKind = "SELL" | "RENT" | "SHARE" | "GROUP_BUY";
export type MarketplaceListingStatus = "AVAILABLE" | "RESERVED" | "COMPLETED" | "CANCELLED";
export type MarketplaceListing = {
  id: string;
  ownerMemberId: string;
  authorNickname?: string;
  viewerIsBuyer?: boolean;
  kind: MarketplaceListingKind;
  status: MarketplaceListingStatus;
  title: string;
  description: string;
  priceKrw: number | null;
  createdAt: string;
  updatedAt: string;
  version: number;
  imageUrl?: string | null;
  neighborhoodId?: string | null;
  neighborhoodName?: string | null;
};

export type CreateMarketplaceListingInput = {
  kind: MarketplaceListingKind;
  title: string;
  description: string;
  priceKrw: number | null;
  neighborhoodId: string | null;
};

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly problem: ProblemDetail,
  ) {
    super(problem.detail ?? problem.title ?? "TownPet API request failed");
    this.name = "ApiError";
  }
}

/** Small transport seam; feature code keeps endpoint details in one client module. */
export async function apiFetch<T>(path: string, init?: RequestInit): Promise<T> {
  const startedAt = typeof performance === "undefined" ? 0 : performance.now();
  const method = init?.method?.toUpperCase() ?? "GET";
  const csrf = document.cookie
    .split("; ")
    .find((cookie) => cookie.startsWith("XSRF-TOKEN="))
    ?.split("=")[1];
  const deadline = method === "GET" ? withDeadline(init?.signal) : null;
  try {
    return await sendRequest<T>(path, deadline ? { ...init, signal: deadline.signal } : init, method, csrf, startedAt);
  } finally {
    deadline?.clear();
  }
}

const GET_TIMEOUT_MS = 15_000;

/** A stalled read ends as an error the page can show; writes are never cut off half way. */
function withDeadline(callerSignal?: AbortSignal | null) {
  const controller = new AbortController();
  const abort = () => controller.abort(callerSignal?.reason);
  if (callerSignal?.aborted) abort();
  callerSignal?.addEventListener("abort", abort, { once: true });
  const timer = setTimeout(() => controller.abort(new DOMException("The request timed out.", "TimeoutError")), GET_TIMEOUT_MS);
  return {
    signal: controller.signal,
    clear() {
      clearTimeout(timer);
      callerSignal?.removeEventListener("abort", abort);
    },
  };
}

async function sendRequest<T>(path: string, init: RequestInit | undefined, method: string, csrf: string | undefined, startedAt: number): Promise<T> {
  const response = await fetch(path, {
    credentials: "include",
    ...init,
    headers: {
      accept: "application/json",
      ...(method !== "GET" && method !== "HEAD" && csrf
        ? { "X-XSRF-TOKEN": decodeURIComponent(csrf) }
        : {}),
      ...init?.headers,
    },
  });
  const body = await response.text();

  if (!response.ok) {
    let problem: ProblemDetail = {};
    if (body) {
      try {
        problem = JSON.parse(body) as ProblemDetail;
      } catch {
        problem = { detail: body };
      }
    }
    recordApiTiming(path, response.status, startedAt ? performance.now() - startedAt : 0);
    throw new ApiError(response.status, problem);
  }

  const result = (body ? JSON.parse(body) : undefined) as T;
  recordApiTiming(path, response.status, startedAt ? performance.now() - startedAt : 0);
  return result;
}

type CachedGetEntry = { value: unknown; expiresAt: number };
const cachedGetEntries = new Map<string, CachedGetEntry>();
const cachedGetRequests = new Map<string, Promise<unknown>>();

function abortError() {
  return new DOMException("The operation was aborted.", "AbortError");
}

function withAbortSignal<T>(request: Promise<T>, signal?: AbortSignal) {
  if (!signal) return request;
  return new Promise<T>((resolve, reject) => {
    if (signal.aborted) {
      reject(abortError());
      return;
    }
    const cleanup = () => signal.removeEventListener("abort", handleAbort);
    const handleAbort = () => {
      cleanup();
      reject(abortError());
    };
    signal.addEventListener("abort", handleAbort, { once: true });
    request.then(
      (value) => { cleanup(); resolve(value); },
      (error: unknown) => { cleanup(); reject(error); },
    );
  });
}

function cachedGet<T>(key: string, path: string, signal: AbortSignal | undefined, ttlMs: number) {
  if (import.meta.env.MODE === "test") return apiFetch<T>(path, { signal });
  const now = Date.now();
  const cached = cachedGetEntries.get(key);
  if (cached && cached.expiresAt > now) {
    return withAbortSignal(Promise.resolve(cached.value as T), signal);
  }

  let request = cachedGetRequests.get(key) as Promise<T> | undefined;
  if (!request) {
    request = apiFetch<T>(path).then((value) => {
      // An invalidated request may still resolve; it must not write its old response back.
      if (cachedGetRequests.get(key) === request) {
        cachedGetEntries.set(key, { value, expiresAt: Date.now() + ttlMs });
      }
      return value;
    });
    cachedGetRequests.set(key, request);
    void request.then(
      () => { if (cachedGetRequests.get(key) === request) cachedGetRequests.delete(key); },
      () => { if (cachedGetRequests.get(key) === request) cachedGetRequests.delete(key); },
    );
  }
  return withAbortSignal(request, signal);
}

function invalidateCachedGet(key: string) {
  cachedGetEntries.delete(key);
  cachedGetRequests.delete(key);
}

function invalidateCachedGets(prefix: string) {
  for (const key of new Set([...cachedGetEntries.keys(), ...cachedGetRequests.keys()])) {
    if (key.startsWith(prefix)) invalidateCachedGet(key);
  }
}

const FEED_TTL_MS = 30_000;

function feedPage<T>(path: string, signal?: AbortSignal) {
  return cachedGet<T>(`feed:${path}`, path, signal, FEED_TTL_MS);
}

export const STORED_CURSORS_PREFIX = "townpet:cursors:";

function forgetStoredCursors() {
  try {
    for (const key of Object.keys(sessionStorage)) {
      if (key.startsWith(STORED_CURSORS_PREFIX)) sessionStorage.removeItem(key);
    }
  } catch {
    // Storage can be unavailable; then nothing was stored either.
  }
}

/** Drops viewer-dependent responses so the next account never sees the previous one's data. */
function notifyAuthChange() {
  invalidateCachedGets("member:");
  invalidateCachedGets("publication:");
  invalidateCachedGets("feed:");
  forgetStoredCursors();
  window.dispatchEvent(new Event("townpet:auth-change"));
}

let csrfRequest: Promise<string> | null = null;

function csrfCookie() {
  return document.cookie
    .split("; ")
    .find((cookie) => cookie.startsWith("XSRF-TOKEN="))
    ?.split("=")[1];
}

export function getCsrfToken(): Promise<string> {
  const cookieToken = csrfCookie();
  if (cookieToken) return Promise.resolve(decodeURIComponent(cookieToken));
  if (!csrfRequest) {
    csrfRequest = apiFetch<{ token: string }>("/api/v1/auth/csrf")
      .then((response) => response.token)
      .finally(() => { csrfRequest = null; });
  }
  return csrfRequest;
}

const LIST_NEUTRAL_WRITES = /\/(view|share|log|web-vitals|client-errors|like)$|^\/api\/acquisition\/events$/;

export async function apiMutate<T>(path: string, init: RequestInit): Promise<T> {
  const csrfToken = await getCsrfToken();
  const result = await apiFetch<T>(path, {
    ...init,
    headers: {
      ...(init.headers ?? {}),
      "X-XSRF-TOKEN": csrfToken,
    },
  });
  // Most writes can change a list. Opening a post cannot, and must keep the list for "back".
  if (!LIST_NEUTRAL_WRITES.test(path)) invalidateCachedGets("feed:");
  return result;
}

function currentMember(signal?: AbortSignal) {
  return apiFetch<Member>("/api/v1/members/me", { signal });
}

async function mutate<T>(path: string, init: RequestInit): Promise<T> {
  return apiMutate<T>(path, init);
}

const jsonHeaders = { "content-type": "application/json" };

/** Something other people rely on, which the member has to end before deleting the account. */
export type OpenActivity = {
  kind: "MARKETPLACE_LISTING" | "GATHERING" | "CARE_REQUEST" | "LOST_FOUND_ALERT";
  id: string;
  title: string;
};

export const authApi = {
  async login(email: string, password: string) {
    const session = await mutate<Session>("/api/v1/auth/sessions", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify({ email: email.trim(), password }),
    });
    notifyAuthChange();
    return session;
  },
  async logout() {
    const result = await mutate<void>("/api/v1/auth/sessions/current", { method: "DELETE" });
    clearDrafts();
    notifyAuthChange();
    return result;
  },
  accountDeletionBlockers() {
    return apiFetch<{ openActivities: OpenActivity[] }>("/api/v1/auth/account-deletion");
  },
  changePassword(currentPassword: string, newPassword: string) {
    return mutate<void>("/api/v1/auth/password", { method: "PUT", headers: jsonHeaders, body: JSON.stringify({ currentPassword, newPassword }) });
  },
  changeModeratorPassword(currentPassword: string, newPassword: string, code: string) {
    return mutate<void>("/api/admin/password", { method: "PUT", headers: jsonHeaders, body: JSON.stringify({ currentPassword, newPassword, code }) });
  },
  async deleteAccount(password: string) {
    await mutate<void>("/api/v1/auth/account-deletion", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify({ password }),
    });
    clearDrafts();
    notifyAuthChange();
  },
  register(input: { email: string; password: string; nickname: string; agreed: boolean; termsVersion: number; privacyVersion: number }) {
    return mutate<void>("/api/v1/auth/registrations", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify(input),
    });
  },
  requestPasswordReset(email: string) {
    return mutate<void>("/api/v1/auth/password-resets", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify({ email: email.trim() }),
    });
  },
  async confirmPasswordReset(token: string, newPassword: string) {
    const result = await mutate<{ signedIn: boolean }>("/api/v1/auth/password-resets/confirmations", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify({ token: token.trim(), newPassword }),
    });
    notifyAuthChange();
    return result;
  },
  requestEmailVerification(email: string) {
    return mutate<void>("/api/v1/auth/email-verifications", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify({ email: email.trim() }),
    });
  },
  /** Without a password it works only in the browser that signed up. */
  async confirmEmailVerification(token: string, password?: string) {
    const result = await mutate<{ signedIn: boolean }>("/api/v1/auth/email-verifications/confirmations", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify({ token: token.trim(), password }),
    });
    notifyAuthChange();
    return result;
  },
  startMfaEnrollment() {
    return mutate<{ secret: string; otpauthUri: string; expiresAt: string }>(
      "/api/v1/auth/mfa/enrollment",
      { method: "POST" },
    );
  },
  confirmMfaEnrollment(code: string) {
    return mutate<{ recoveryCodes: string[] }>("/api/v1/auth/mfa/enrollment/confirm", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify({ code: code.trim() }),
    });
  },
  verifyMfa(code: string) {
    return mutate<void>("/api/v1/auth/mfa/verify", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify({ code: code.trim() }),
    });
  },
  useMfaRecoveryCode(code: string) {
    return mutate<void>("/api/v1/auth/mfa/recovery", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify({ code: code.trim() }),
    });
  },
};

export const memberApi = {
  current: currentMember,
  profile(memberId: string, signal?: AbortSignal) {
    return apiFetch<PublicMember>(`/api/v1/members/${encodeURIComponent(memberId)}`, { signal });
  },
  publicPublications(memberId: string, signal?: AbortSignal) {
    return apiFetch<PublicMemberPublication[]>(`/api/v1/members/${encodeURIComponent(memberId)}/publications`, { signal });
  },
  publicComments(memberId: string, signal?: AbortSignal) {
    return apiFetch<PublicMemberComment[]>(`/api/v1/members/${encodeURIComponent(memberId)}/comments`, { signal });
  },
  publicReactions(memberId: string, signal?: AbortSignal) {
    return apiFetch<PublicMemberReaction[]>(`/api/v1/members/${encodeURIComponent(memberId)}/reactions`, { signal });
  },
  publicPosts(memberId: string, signal?: AbortSignal) {
    return apiFetch<ActivityItem[]>(`/api/v1/members/${encodeURIComponent(memberId)}/activity`, { signal });
  },
  myPosts(input: PageRequest & PostSearch & { deleted?: boolean }, signal?: AbortSignal) {
    return listPage<Publication>("/api/v1/publications/mine", input, signal);
  },
  bookmarks(signal?: AbortSignal) {
    return cachedGet<string[]>("member:bookmarks", "/api/v1/members/me/bookmarks", signal, 15_000);
  },
  savedPosts(input: PageRequest & PostSearch, signal?: AbortSignal) {
    return listPage<Publication>("/api/v1/members/me/bookmarks/publications", input, signal);
  },
  changeNickname(nickname: string) { return mutate<{ nickname: string }>("/api/v1/members/me/nickname", { method: "PUT", headers: jsonHeaders, body: JSON.stringify({ nickname }) }); },
  updateOnboarding(input: OnboardingInput) {
    return mutate<Member>("/api/v1/members/me/onboarding", {
      method: "PUT",
      headers: jsonHeaders,
      body: JSON.stringify(input),
    });
  },
  updateProfile(input: { bio?: string; showPublicPosts: boolean; showPublicComments: boolean; showPublicPets: boolean; showPublicReactions: boolean }) {
    return mutate<Member>("/api/v1/members/me/profile", {
      method: "PUT",
      headers: jsonHeaders,
      body: JSON.stringify(input),
    });
  },
};

export const catalogApi = {
  neighborhoods(signal?: AbortSignal) {
    return cachedGet<Neighborhood[]>("catalog:neighborhoods", "/api/v1/catalog/neighborhoods", signal, 5 * 60_000);
  },
  neighborhood(slug: string, signal?: AbortSignal) {
    const path = `/api/v1/catalog/neighborhoods/${encodeURIComponent(slug)}`;
    return cachedGet<Neighborhood>(`catalog:neighborhood:${slug}`, path, signal, 5 * 60_000);
  },
  breed(code: string, signal?: AbortSignal) {
    const path = `/api/v1/catalog/breeds/${encodeURIComponent(code)}`;
    return cachedGet<Breed>(`catalog:breed:${code}`, path, signal, 5 * 60_000);
  },
};

type PageRequest = { cursor?: string | null; limit?: number };
type PostSearch = { query?: string; searchField?: string };

/** Reads one page of a list; what was left empty is not sent. */
function listPage<T>(path: string, input: Record<string, unknown>, signal?: AbortSignal): Promise<{ items: T[]; nextCursor: string | null }> {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(input)) if (value || value === 0) search.set(key, String(value));
  return apiFetch<{ items?: T[]; nextCursor?: string | null }>(`${path}?${search}`, { signal })
    .then((page) => ({ items: Array.isArray(page?.items) ? page.items : [], nextCursor: page?.nextCursor ?? null }));
}

export const localResourceApi = {
  list(kind?: LocalResourceKind, query = "", signal?: AbortSignal) {
    const search = new URLSearchParams();
    if (kind) search.set("kind", kind);
    if (query.trim()) search.set("query", query.trim());
    return apiFetch<LocalResource[]>(`/api/v1/local-resources?${search}`, { signal });
  },
  detail(resourceId: string, signal?: AbortSignal) {
    return apiFetch<LocalResource>(`/api/v1/local-resources/${encodeURIComponent(resourceId)}`, { signal });
  },
};

export const gatheringApi = {
  list(input: PageRequest & { neighborhoodId?: string }, signal?: AbortSignal) { return listPage<Gathering>("/api/v1/gatherings", input, signal); },
  detail(id: string, signal?: AbortSignal) { return apiFetch<Gathering>(`/api/v1/gatherings/${encodeURIComponent(id)}`, { signal }); },
  create(input: { title: string; description: string; location: string; neighborhoodId: string | null; startsAt: string; capacity: number }) { return mutate<Gathering>("/api/v1/gatherings", { method: "POST", headers: jsonHeaders, body: JSON.stringify(input) }); },
  update(id: string, input: { title: string; description: string; location: string; neighborhoodId: string | null; startsAt: string; capacity: number; version: number }) { return mutate<Gathering>(`/api/v1/gatherings/${encodeURIComponent(id)}`, { method: "PUT", headers: jsonHeaders, body: JSON.stringify(input) }); },
  participants(id: string, signal?: AbortSignal) { return apiFetch<Array<{ memberId: string; nickname: string }>>(`/api/v1/gatherings/${encodeURIComponent(id)}/participants`, { signal }); },
  join(id: string) { return mutate<Gathering>(`/api/v1/gatherings/${encodeURIComponent(id)}/participants`, { method: "POST", headers: jsonHeaders }); },
  leave(id: string) { return mutate<Gathering>(`/api/v1/gatherings/${encodeURIComponent(id)}/participants/me`, { method: "DELETE", headers: jsonHeaders }); },
  remove(id: string, memberId: string) { return mutate<Gathering>(`/api/v1/gatherings/${encodeURIComponent(id)}/participants/${encodeURIComponent(memberId)}`, { method: "DELETE" }); },
  cancel(id: string) { return mutate<Gathering>(`/api/v1/gatherings/${encodeURIComponent(id)}/cancel`, { method: "PATCH", headers: jsonHeaders }); },
};

export const adoptionApi = {
  create(input: { title: string; description: string; species: string; breed?: string; neighborhoodId: string | null }) {
    return mutate<AdoptionListing>("/api/v1/adoptions", { method: "POST", headers: jsonHeaders, body: JSON.stringify(input) });
  },
  detail(id: string, signal?: AbortSignal) { return apiFetch<AdoptionListing>(`/api/v1/adoptions/${encodeURIComponent(id)}`, { signal }); },
  update(id: string, input: { title: string; description: string; species: string; breed?: string; neighborhoodId: string | null; version: number }) { return mutate<AdoptionListing>(`/api/v1/adoptions/${encodeURIComponent(id)}`, { method: "PUT", headers: jsonHeaders, body: JSON.stringify(input) }); },
  changeStatus(id: string, status: "OPEN" | "RESERVED" | "ADOPTED", version: number) { return mutate<AdoptionListing>(`/api/v1/adoptions/${encodeURIComponent(id)}/status`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ status, version }) }); },
};

export const trustApi = {
  report(input: { targetType: string; targetId: string; reason: TrustReportReason; detail?: string }) { return mutate("/api/v1/trust-reports", { method: "POST", headers: jsonHeaders, body: JSON.stringify(input) }); },
};

export type AdminMember = { id: string; nickname: string; email: string | null; role: "MEMBER" | "MODERATOR"; joinedAt: string; deletedAt: string | null; suspended: boolean; suspendedUntil: string | null; suspensionReason: string | null };
export type AdminMemberDetail = {
  member: AdminMember;
  posts: Array<{ kind: string; id: string; title: string; path: string; hidden: boolean; createdAt: string }>;
  reports: Array<{ id: string; targetType: string; reason: string; status: string; createdAt: string }>;
  actions: Array<{ id: string; targetType: string; action: string; reason: string | null; createdAt: string }>;
};
export const adminMemberApi = {
  /** A POST, so that an email address stays out of the access log. */
  search(query: string, suspendedOnly: boolean, cursor: string | null, signal?: AbortSignal) { return mutate<{ items: AdminMember[]; nextCursor: string | null }>("/api/admin/members/search", { method: "POST", headers: jsonHeaders, body: JSON.stringify({ query, suspendedOnly, cursor }), signal }); },
  get(id: string, signal?: AbortSignal) { return apiFetch<AdminMemberDetail>(`/api/admin/members/${encodeURIComponent(id)}`, { signal }); },
};

export type MemberAction = "warn" | "sanction" | "lift-sanction" | "hide-content" | "restore-content" | "reset-nickname" | "reset-bio";
export const adminModerationApi = {
  blockGuest(kind: "PUBLICATION" | "COMMENT", contentId: string) { return apiMutate<void>("/api/admin/guest-blocks", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ kind, contentId }) }); },
  reviewReport(id: string, status: "REVIEWED" | "REJECTED") { return mutate(`/api/admin/reports/${encodeURIComponent(id)}`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ status }) }); },
  async setPublicationVisibility(id: string, visible: boolean, reason: string) {
    const result = await mutate<{ id: string; lifecycle: string }>(`/api/admin/moderation/posts/${encodeURIComponent(id)}/visibility`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ visible, reason }) });
    invalidateCachedGet(`publication:${id}`);
    return result;
  },
  setContentVisibility(kind: ContentKind, id: string, visible: boolean, reason: string) {
    return mutate<{ kind: ContentKind; id: string; visible: boolean }>(`/api/admin/moderation/content/${kind}/${encodeURIComponent(id)}/visibility`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ visible, reason }) });
  },
  /** The server takes at most 100 reports at once, which is also as many as the queue shows. */
  reviewReports(ids: string[], status: "REVIEWED" | "REJECTED") { return mutate<{ updated: number; status: string }>("/api/reports/bulk", { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ ids, status }) }); },
  moderateComment(id: string, action: "DELETE" | "RESTORE", reason: string) { return mutate<AdminComment>(`/api/admin/comments/${encodeURIComponent(id)}/moderation`, { method: "POST", headers: jsonHeaders, body: JSON.stringify({ action, reason }) }); },
  async memberAction(action: MemberAction, memberId: string, reason: string, days?: number) {
    const result = await mutate<{ memberId: string; action: string; affectedPublications: number }>(`/api/admin/moderation/users/${action}`, { method: "POST", headers: jsonHeaders, body: JSON.stringify({ memberId, reason, days }) });
    invalidateCachedGets("publication:");
    return result;
  },
  mediaCleanup(dryRun: boolean) { return mutate<{ candidateCount: number; candidateBytes: number; deletedCount: number; observedAt: string }>(`/api/v1/operations/media/uploads/cleanup?dryRun=${dryRun}`, { method: "POST" }); },
};

/** Every kind of member post other than publications. */
export type ContentKind = "MARKETPLACE" | "ADOPTION" | "LOST_FOUND" | "HOSPITAL_REVIEW" | "GATHERING" | "CARE_REQUEST" | "VOLUNTEER" | "SIGHTING";
export type HiddenContent = { kind: ContentKind; id: string; title: string; excerpt: string; reason: string | null; hiddenAt: string };
export type HiddenPost = { id: string; title: string; excerpt: string; guest: boolean; reason: string | null; hiddenAt: string };

export type AdminComment = {
  id: string;
  path: string;
  parentCommentId: string | null;
  authorType: "MEMBER" | "GUEST";
  authorMemberId: string | null;
  authorNickname: string | null;
  lifecycle: "ACTIVE" | "DELETED" | "MODERATOR_DELETED";
  body: string;
  createdAt: string;
  updatedAt: string;
  version: number;
};
/** `posts` and `comments` are the guests' ones. */
export type PostingSwitches = { posts: boolean; comments: boolean; memberWriting: boolean; signUp: boolean };
export const exampleMemberApi = {
  ids(signal?: AbortSignal) { return cachedGet<{ ids: string[] }>("example-members", "/api/v1/example-members", signal, 3_600_000); },
};

export const postingRulesApi = {
  get(signal?: AbortSignal) { return apiFetch<PostingSwitches>("/api/v1/posting-rules", { signal }); },
};

export const policyApi = {
  get(key: string, signal?: AbortSignal) { return apiFetch<PublishedPolicy>(`/api/v1/policies/${key}`, { signal }); },
};

export const adminPolicyApi = {
  get(key: string, signal?: AbortSignal) { return apiFetch<PolicyDraft>(`/api/admin/policies?key=${encodeURIComponent(key)}`, { signal }); },
  update(input: { key: string; title: string; body: string }) { return mutate<PolicyDraft>("/api/admin/policies", { method: "PUT", headers: jsonHeaders, body: JSON.stringify(input) }); },
  publish(key: string) { return mutate<PolicyDraft>(`/api/admin/policies/${encodeURIComponent(key)}/publish`, { method: "POST" }); },
};

/** Tells the header that its unread count is out of date. */
export const NOTIFICATIONS_READ = "townpet:notifications-read";

export type NotificationEmails = { sightings: boolean; comments: boolean; applications: boolean };

export const notificationApi = {
  emails(signal?: AbortSignal) { return apiFetch<NotificationEmails & { email: string }>("/api/v1/members/me/notification-emails", { signal }); },
  saveEmails(choice: NotificationEmails) { return mutate<NotificationEmails>("/api/v1/members/me/notification-emails", { method: "PUT", headers: jsonHeaders, body: JSON.stringify(choice) }); },
  turnOffEmails(token: string) { return mutate<void>(`/api/v1/notification-emails/unsubscribe?token=${encodeURIComponent(token)}`, { method: "POST" }); },
  list(unread = false, signal?: AbortSignal) { return apiFetch<Notification[]>(`/api/v1/notifications${unread ? "?unread=true" : ""}`, { signal }); },
  unreadCount(signal?: AbortSignal) { return apiFetch<{ count: number }>("/api/v1/notifications/unread-count", { signal }); },
  async markRead(id: string) {
    const updated = await mutate<Notification>(`/api/v1/notifications/${encodeURIComponent(id)}/read`, { method: "PATCH", headers: jsonHeaders });
    window.dispatchEvent(new Event(NOTIFICATIONS_READ));
    return updated;
  },
  async markAllRead() {
    await mutate<{ count: number }>("/api/v1/notifications/read-all", { method: "PATCH", headers: jsonHeaders });
    window.dispatchEvent(new Event(NOTIFICATIONS_READ));
  },
};

export const publicationApi = {
  create(input: CreatePublicationInput) {
    return mutate<Publication>("/api/v1/publications", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify(input),
    });
  },
  detail(publicationId: string, signal?: AbortSignal) {
    const path = `/api/v1/publications/${encodeURIComponent(publicationId)}`;
    return cachedGet<Publication>(`publication:${publicationId}`, path, signal, 30_000);
  },
  attachments(target: PostTarget, signal?: AbortSignal) {
    return apiFetch<PublicationAttachment[]>(`${postUrl(target)}/attachments`, { signal });
  },
  async edit(publicationId: string, input: EditPublicationInput) {
    const updated = await mutate<Publication>(`/api/v1/publications/${encodeURIComponent(publicationId)}`, {
      method: "PUT",
      headers: jsonHeaders,
      body: JSON.stringify(input),
    });
    invalidateCachedGet(`publication:${publicationId}`);
    return updated;
  },
  async delete(publicationId: string, version: number) {
    const result = await mutate<void>(`/api/v1/publications/${encodeURIComponent(publicationId)}`, {
      method: "DELETE",
      headers: jsonHeaders,
      body: JSON.stringify({ version }),
    });
    invalidateCachedGet(`publication:${publicationId}`);
    return result;
  },
  share(publicationId: string) {
    return mutate<{ path: string }>(`/api/posts/${encodeURIComponent(publicationId)}/share`, {
      method: "POST",
    });
  },
  view(publicationId: string) {
    return mutate<PublicationStats>(`/api/posts/${encodeURIComponent(publicationId)}/view`, { method: "POST" });
  },
  stats(publicationId: string, signal?: AbortSignal) {
    return apiFetch<PublicationStats>(`/api/posts/${encodeURIComponent(publicationId)}/stats`, { signal });
  },
  comments(target: CommentTarget, signal?: AbortSignal, cursor?: string | null) {
    const query = cursor ? `?cursor=${encodeURIComponent(cursor)}` : "";
    return apiFetch<{ items?: Comment[]; nextCursor?: string | null }>(
      `${commentsUrl(target)}${query}`,
      { signal },
    ).then((response) => ({ items: Array.isArray(response?.items) ? response.items : [], nextCursor: response?.nextCursor ?? null }));
  },
  createComment(target: CommentTarget, input: CreateCommentInput) {
    return mutate<Comment>(
      commentsUrl(target),
      {
        method: "POST",
        headers: jsonHeaders,
        body: JSON.stringify(input),
      },
    );
  },
  editComment(target: CommentTarget, commentId: string, input: { body: string; version: number }) {
    return mutate<Comment>(`${commentsUrl(target)}/${encodeURIComponent(commentId)}`, {
      method: "PATCH", headers: jsonHeaders, body: JSON.stringify(input),
    });
  },
  likeComment(target: CommentTarget, commentId: string, active: boolean) {
    return mutate<Reaction>(`${commentsUrl(target)}/${encodeURIComponent(commentId)}/like`, {
      method: "PUT", headers: jsonHeaders, body: JSON.stringify({ active }),
    });
  },
  deleteComment(target: CommentTarget, commentId: string, version: number) {
    return mutate<void>(
      `${commentsUrl(target)}/${encodeURIComponent(commentId)}`,
      {
        method: "DELETE",
        headers: jsonHeaders,
        body: JSON.stringify({ version }),
      },
    );
  },
  reaction(publicationId: string, signal?: AbortSignal) {
    return apiFetch<Reaction>(
      `/api/v1/publications/${encodeURIComponent(publicationId)}/reaction`,
      { signal },
    );
  },
  setReaction(publicationId: string, active: boolean) {
    return mutate<Reaction>(
      `/api/v1/publications/${encodeURIComponent(publicationId)}/reaction`,
      {
        method: "PUT",
        headers: jsonHeaders,
        body: JSON.stringify({ active }),
      },
    );
  },
  bookmark(publicationId: string, signal?: AbortSignal) {
    return apiFetch<Bookmark>(
      `/api/v1/publications/${encodeURIComponent(publicationId)}/bookmark`,
      { signal },
    );
  },
  async setBookmark(publicationId: string, active: boolean) {
    const result = await mutate<Bookmark>(
      `/api/v1/publications/${encodeURIComponent(publicationId)}/bookmark`,
      {
        method: "PUT",
        headers: jsonHeaders,
        body: JSON.stringify({ active }),
      },
    );
    invalidateCachedGet("member:bookmarks");
    return result;
  },
  relationship(memberId: string, signal?: AbortSignal) {
    return apiFetch<Relationship>(
      `/api/v1/members/${encodeURIComponent(memberId)}/relationship`,
      { signal },
    );
  },
  async setRelationship(memberId: string, following: boolean, blocking: boolean) {
    const result = await mutate<Relationship>(
      `/api/v1/members/${encodeURIComponent(memberId)}/relationship`,
      {
        method: "PUT",
        headers: jsonHeaders,
        body: JSON.stringify({ following, blocking }),
      },
    );
    // Blocking hides the member's posts, and the cache does not know who wrote each one.
    invalidateCachedGets("publication:");
    return result;
  },
  feed({
    cursor,
    limit = 20,
    signal,
    query,
    searchField = "ALL",
    from,
    to,
    animalInterestCodes,
    type,
  }: {
    cursor?: string;
    limit?: number;
    signal?: AbortSignal;
    query?: string;
    searchField?: "ALL" | "TITLE" | "BODY";
    from?: string;
    to?: string;
    animalInterestCodes?: string[];
    type?: string;
  } = {}) {
    const search = new URLSearchParams({ limit: String(limit) });
    if (cursor) search.set("cursor", cursor);
    if (query) search.set("query", query);
    if (searchField !== "ALL") search.set("searchField", searchField);
    if (from) search.set("from", from);
    if (to) search.set("to", to);
    if (animalInterestCodes) search.set("animals", animalInterestCodes.join(","));
    if (type) search.set("type", type);
    return feedPage<FeedPageResponse>(`/api/v1/discovery?${search}`, signal).then(normalizeFeedPage);
  },
  /** Everything posted about one neighborhood, newest first. */
  town(neighborhoodId: string, cursor?: string, signal?: AbortSignal) {
    return feedPage<FeedPageResponse>(`/api/v1/discovery/neighborhoods/${encodeURIComponent(neighborhoodId)}?limit=20${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ""}`, signal).then(normalizeFeedPage);
  },
  following(cursor?: string, signal?: AbortSignal) {
    return apiFetch<FeedPageResponse>(`/api/v1/discovery/following?limit=20${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ""}`, { signal }).then(normalizeFeedPage);
  },
  /** `fill` tops a short list up with the newest posts that drew the most likes and comments. */
  popular({ limit = 20, cursor, signal, query, searchField = "ALL", fill = false }: {
    fill?: boolean;
    limit?: number;
    cursor?: string;
    signal?: AbortSignal;
    query?: string;
    searchField?: "ALL" | "TITLE" | "BODY";
  } = {}) {
    const search = new URLSearchParams({ limit: String(limit) });
    if (cursor) search.set("cursor", cursor);
    if (query) search.set("query", query);
    if (searchField !== "ALL") search.set("searchField", searchField);
    if (fill) search.set("fill", "true");
    return feedPage<PopularFeedPageResponse>(`/api/v1/discovery/popular?${search}`, signal).then(normalizePopularFeedPage);
  },
};

export const communityApi = {
  feed(
    animalCode: string,
    board = "all",
    options: {
      cursor?: string;
      limit?: number;
      signal?: AbortSignal;
      query?: string;
      searchField?: "ALL" | "TITLE" | "BODY";
      sort?: "LATEST" | "POPULAR";
    } = {},
  ) {
    const search = new URLSearchParams({
      board,
      limit: String(options.limit ?? 20),
    });
    if (options.cursor) search.set("cursor", options.cursor);
    if (options.query) search.set("query", options.query);
    if (options.searchField && options.searchField !== "ALL") search.set("searchField", options.searchField);
    if (options.sort === "POPULAR") search.set("sort", options.sort);
    return feedPage<CommunityFeedPage & FeedPageResponse>(
      `/api/v1/communities/${encodeURIComponent(animalCode)}/feed?${search}`,
      options.signal,
    ).then((response) => ({
      ...normalizeFeedPage(response),
      animalCode: response?.animalCode ?? animalCode,
      board: response?.board ?? board,
    }));
  },
};

export const commonBoardApi = {
  feed(
    board = "all",
    options: {
      cursor?: string;
      limit?: number;
      signal?: AbortSignal;
      query?: string;
      searchField?: "ALL" | "TITLE" | "BODY";
    } = {},
  ) {
    const search = new URLSearchParams({
      limit: String(options.limit ?? 20),
    });
    if (options.cursor) search.set("cursor", options.cursor);
    if (options.query) search.set("query", options.query);
    if (options.searchField && options.searchField !== "ALL") search.set("searchField", options.searchField);
    return feedPage<FeedPageResponse>(
      `/api/v1/boards/${encodeURIComponent(board)}/feed?${search}`,
      options.signal,
    ).then(normalizeFeedPage);
  },
};

export const mediaApi = {
  create(input: { checksumSha256: string; contentType: string; byteSize: number }) { return mutate<MediaUpload>("/api/v1/media/uploads", { method: "POST", headers: jsonHeaders, body: JSON.stringify(input) }); },
  async uploadPresigned(asset: MediaUpload, file: File) {
    // Local/test storage intentionally keeps the existing server-side path;
    // production MinIO returns an absolute presigned URL.
    if (asset.uploadUrl.startsWith("/api/")) {
      await this.uploadContent(asset.id, file);
      return;
    }
    const form = new FormData();
    Object.entries(asset.uploadFields ?? {}).forEach(([key, value]) => form.append(key, value));
    if (asset.uploadFields && Object.keys(asset.uploadFields).length > 0 && !asset.uploadFields.key) {
      form.append("key", asset.objectKey);
    }
    if (asset.uploadFields && Object.keys(asset.uploadFields).length > 0 && !asset.uploadFields["Content-Type"]) {
      form.append("Content-Type", asset.contentType);
    }
    form.append("file", file);
    const response = await fetch(asset.uploadUrl, {
      method: asset.uploadFields && Object.keys(asset.uploadFields).length > 0 ? "POST" : "PUT",
      headers: asset.uploadFields && Object.keys(asset.uploadFields).length > 0 ? undefined : { "content-type": file.type },
      body: asset.uploadFields && Object.keys(asset.uploadFields).length > 0 ? form : file,
    });
    if (!response.ok) throw new ApiError(response.status, { detail: "Media upload failed" });
  },
  uploadContent(id: string, file: File) { const body = new FormData(); body.append("file", file); return mutate<MediaUpload>(`/api/v1/media/uploads/${encodeURIComponent(id)}/content`, { method: "PUT", body }); },
  finalize(id: string, checksumSha256: string) { return mutate<MediaUpload>(`/api/v1/media/uploads/${encodeURIComponent(id)}/finalize`, { method: "POST", headers: jsonHeaders, body: JSON.stringify({ checksumSha256 }) }); },
  attach(id: string, target: PostTarget) { return mutate<MediaUpload>(`/api/v1/media/uploads/${encodeURIComponent(id)}/attachments/${target.kind ? `contents/${target.kind}` : "publications"}/${encodeURIComponent(target.id)}`, { method: "POST", headers: jsonHeaders }); },
  remove(id: string) { return mutate<void>(`/api/v1/media/uploads/${encodeURIComponent(id)}`, { method: "DELETE" }); },
};

export const guestApi = {
  createPublication(input: { password: string; title: string; body: string; bodyStyles?: BodyStyle[]; type?: Publication["type"]; animalInterestCode?: string; animalCommunityCodes?: string[] }) {
    return mutate<{ id: string }>("/api/guest/posts", {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify(input),
    });
  },
  createComment(target: CommentTarget, input: { password: string; body: string; parentCommentId?: string }) {
    return mutate<Comment>(guestCommentsUrl(target), {
      method: "POST", headers: jsonHeaders, body: JSON.stringify(input),
    });
  },
  deleteComment(target: CommentTarget, commentId: string, input: { password: string; version: number }) {
    return mutate<void>(`${guestCommentsUrl(target)}/${encodeURIComponent(commentId)}`, {
      method: "DELETE", headers: jsonHeaders, body: JSON.stringify(input),
    });
  },
  editComment(target: CommentTarget, commentId: string, input: { password: string; version: number; body: string }) {
    return mutate<Comment>(`${guestCommentsUrl(target)}/${encodeURIComponent(commentId)}`, {
      method: "PATCH", headers: jsonHeaders, body: JSON.stringify(input),
    });
  },
  async updatePublication(publicationId: string, input: { password: string; title: string; body: string; bodyStyles: BodyStyle[]; version: number }) {
    const result = await mutate<{ id: string; title: string; body: string; bodyStyles?: BodyStyle[]; version: number }>(`/api/guest/posts/${encodeURIComponent(publicationId)}`, {
      method: "PATCH", headers: jsonHeaders, body: JSON.stringify(input),
    });
    invalidateCachedGet(`publication:${publicationId}`);
    return result;
  },
  async deletePublication(publicationId: string, input: { password: string; version: number }) {
    const result = await mutate<void>(`/api/guest/posts/${encodeURIComponent(publicationId)}`, {
      method: "DELETE", headers: jsonHeaders, body: JSON.stringify(input),
    });
    invalidateCachedGet(`publication:${publicationId}`);
    return result;
  },
};

/** One note that the two members of an agreement share. `version` is 0 while there is none. */
export type ContactMemo = { partnerNickname: string; body: string; writtenByMe: boolean; updatedAt: string | null; version: number };
export type ContactPartnerKind = "ADOPTION" | "LOST_FOUND";
export type ContactMemoKind = "CARE" | "VOLUNTEER" | "MARKETPLACE" | ContactPartnerKind;

const contactPartnerPath = (kind: ContactPartnerKind, id: string) => `/api/v1/contact-partners/${kind}/${encodeURIComponent(id)}`;
export const contactPartnerApi = {
  /** Members who commented on the post; for its author only. */
  candidates(kind: ContactPartnerKind, id: string) { return apiFetch<Array<{ id: string; nickname: string }>>(contactPartnerPath(kind, id)); },
  choose(kind: ContactPartnerKind, id: string, memberId: string) { return mutate<void>(contactPartnerPath(kind, id), { method: "PUT", headers: jsonHeaders, body: JSON.stringify({ memberId }) }); },
  leave(kind: ContactPartnerKind, id: string) { return mutate<void>(contactPartnerPath(kind, id), { method: "DELETE" }); },
};

/** Everyone but the two members gets a 404, as if there were no agreement. */
export const contactMemoApi = {
  read(kind: ContactMemoKind, id: string, signal?: AbortSignal) { return apiFetch<ContactMemo>(`/api/v1/contact-memos/${kind}/${encodeURIComponent(id)}`, { signal }); },
  write(kind: ContactMemoKind, id: string, body: string, version: number) { return mutate<ContactMemo>(`/api/v1/contact-memos/${kind}/${encodeURIComponent(id)}`, { method: "PUT", headers: jsonHeaders, body: JSON.stringify({ body, version }) }); },
};

export const careApi = {
  list(input: PageRequest & { neighborhoodId?: string }, signal?: AbortSignal) { return listPage<CareRequest>("/api/v1/care/requests", input, signal); },
  detail(id: string, signal?: AbortSignal) { return apiFetch<CareRequest>(`/api/v1/care/requests/${encodeURIComponent(id)}`, { signal }); },
  applications(id: string, signal?: AbortSignal) { return apiFetch<CareApplication[]>(`/api/v1/care/requests/${encodeURIComponent(id)}/applications`, { signal }); },
  assignment(id: string, signal?: AbortSignal) { return apiFetch<CareAssignment>(`/api/v1/care/requests/${encodeURIComponent(id)}/assignment`, { signal }); },
  create(input: { title: string; description: string; location: string; neighborhoodId: string | null; startsAt: string; endsAt: string; rewardHint?: string }) { return mutate<CareRequest>("/api/v1/care/requests", { method: "POST", headers: jsonHeaders, body: JSON.stringify(input) }); },
  update(id: string, input: { title: string; description: string; location: string; neighborhoodId: string | null; startsAt: string; endsAt: string; rewardHint?: string; version: number }) { return mutate<CareRequest>(`/api/v1/care/requests/${encodeURIComponent(id)}`, { method: "PUT", headers: jsonHeaders, body: JSON.stringify(input) }); },
  cancel(id: string, version: number) { return mutate<CareRequest>(`/api/v1/care/requests/${encodeURIComponent(id)}/cancel`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ version }) }); },
  ownApplication(requestId: string, signal?: AbortSignal) { return apiFetch<CareApplication | undefined>(`/api/v1/care/requests/${encodeURIComponent(requestId)}/applications/me`, { signal }); },
  withdraw(requestId: string) { return mutate<void>(`/api/v1/care/requests/${encodeURIComponent(requestId)}/applications/me`, { method: "DELETE" }); },
  feedbacks(assignmentId: string, signal?: AbortSignal) { return apiFetch<CareFeedback[]>(`/api/v1/care/assignments/${encodeURIComponent(assignmentId)}/feedback`, { signal }); },
  apply(requestId: string, message: string) { return mutate<CareApplication>(`/api/v1/care/requests/${encodeURIComponent(requestId)}/applications`, { method: "POST", headers: jsonHeaders, body: JSON.stringify({ message }) }); },
  accept(requestId: string, applicationId: string, version: number) { return mutate<CareAssignment>(`/api/v1/care/requests/${encodeURIComponent(requestId)}/applications/${encodeURIComponent(applicationId)}/accept`, { method: "POST", headers: jsonHeaders, body: JSON.stringify({ version }) }); },
  decline(requestId: string, applicationId: string, version: number) { return mutate<CareApplication>(`/api/v1/care/requests/${encodeURIComponent(requestId)}/applications/${encodeURIComponent(applicationId)}`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ status: "DECLINED", version }) }); },
  transition(assignmentId: string, status: CareAssignment["status"], version: number) { return mutate<CareAssignment>(`/api/v1/care/assignments/${encodeURIComponent(assignmentId)}/status`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ status, version }) }); },
  feedback(assignmentId: string, body: string) { return mutate(`/api/v1/care/assignments/${encodeURIComponent(assignmentId)}/feedback`, { method: "POST", headers: jsonHeaders, body: JSON.stringify({ body }) }); },
};
export type CareFeedback = { id: string; authorMemberId: string; body: string; createdAt: string };
export type VolunteerApplication = { id: string; applicantMemberId: string; applicantNickname: string; message: string; status: CareApplication["status"]; createdAt: string };
export type ActivityItem = { id: string; kind: ContentKind; title: string; status: string; createdAt: string; targetPath: string };
export const activityApi = {
  list(joined: boolean, signal?: AbortSignal, cursor?: string | null) { return apiFetch<{ items: ActivityItem[]; nextCursor: string | null }>(`/api/v1/members/me/activity?joined=${joined}${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ""}`, { signal }); },
};
export const volunteerApi = { ownApplication(id: string, signal?: AbortSignal) { return apiFetch<VolunteerApplication | undefined>(`/api/v1/volunteer/${encodeURIComponent(id)}/applications/me`, { signal }); }, withdraw(id: string) { return mutate<void>(`/api/v1/volunteer/${encodeURIComponent(id)}/applications/me`, { method: "DELETE" }); }, applications(id: string, signal?: AbortSignal) { return apiFetch<VolunteerApplication[]>(`/api/v1/volunteer/${encodeURIComponent(id)}/applications`, { signal }); }, decide(id: string, applicationId: string, status: "ACCEPTED" | "DECLINED") { return mutate<VolunteerApplication>(`/api/v1/volunteer/${encodeURIComponent(id)}/applications/${encodeURIComponent(applicationId)}`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ status }) }); }, list(input: PageRequest, signal?: AbortSignal) { return listPage<VolunteerOpportunity>("/api/v1/volunteer", input, signal); }, detail(id: string, signal?: AbortSignal) { return apiFetch<VolunteerOpportunity>(`/api/v1/volunteer/${encodeURIComponent(id)}`, { signal }); }, apply(id: string, message: string) { return mutate<void>(`/api/v1/volunteer/${encodeURIComponent(id)}/applications`, { method: "POST", headers: jsonHeaders, body: JSON.stringify({ message }) }); }, create(input: { title: string; description: string; organization: string; location: string; startsAt: string; capacity: number }) { return mutate<VolunteerOpportunity>("/api/v1/volunteer", { method: "POST", headers: jsonHeaders, body: JSON.stringify(input) }); }, update(id: string, input: { title: string; description: string; organization: string; location: string; startsAt: string; capacity: number; version: number }) { return mutate<VolunteerOpportunity>(`/api/v1/volunteer/${encodeURIComponent(id)}`, { method: "PUT", headers: jsonHeaders, body: JSON.stringify(input) }); }, close(id: string, version: number) { return mutate<VolunteerOpportunity>(`/api/v1/volunteer/${encodeURIComponent(id)}/close`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ version }) }); } };
export const hospitalReviewApi = { list(input: PageRequest & { hospital?: string }, signal?: AbortSignal) { return listPage<HospitalReview>("/api/v1/hospital-reviews", input, signal); }, detail(id: string, signal?: AbortSignal) { return apiFetch<HospitalReview>(`/api/v1/hospital-reviews/${encodeURIComponent(id)}`, { signal }); }, create(input: { hospitalName: string; address: string; rating: number; body: string }) { return mutate<HospitalReview>("/api/v1/hospital-reviews", { method: "POST", headers: jsonHeaders, body: JSON.stringify(input) }); }, update(id: string, input: { hospitalName: string; address: string; rating: number; body: string; version: number }) { return mutate<HospitalReview>(`/api/v1/hospital-reviews/${encodeURIComponent(id)}`, { method: "PUT", headers: jsonHeaders, body: JSON.stringify(input) }); }, remove(id: string) { return mutate<void>(`/api/v1/hospital-reviews/${encodeURIComponent(id)}`, { method: "DELETE" }); } };

export const marketplaceApi = {
  list(input: { kind?: MarketplaceListingKind; neighborhoodId?: string; q?: string; searchField?: string; cursor?: string | null; limit?: number }, signal?: AbortSignal) {
    return listPage<MarketplaceListing>("/api/v1/marketplace/listings", input, signal);
  },
  detail(listingId: string, signal?: AbortSignal) {
    return apiFetch<MarketplaceListing>(
      `/api/v1/marketplace/listings/${encodeURIComponent(listingId)}`,
      { signal },
    );
  },
  create(input: CreateMarketplaceListingInput) {
    return mutate<MarketplaceListing>('/api/v1/marketplace/listings', {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify(input),
    });
  },
  update(listingId: string, input: CreateMarketplaceListingInput & { version: number }) {
    return mutate<MarketplaceListing>(
      `/api/v1/marketplace/listings/${encodeURIComponent(listingId)}`,
      { method: "PATCH", headers: jsonHeaders, body: JSON.stringify(input) },
    );
  },
  /** Members who commented on the listing; for its seller only. */
  possibleBuyers(listingId: string) {
    return apiFetch<Array<{ id: string; nickname: string }>>(`/api/v1/marketplace/listings/${encodeURIComponent(listingId)}/possible-buyers`);
  },
  withdraw(listingId: string) {
    return mutate<void>(`/api/v1/marketplace/listings/${encodeURIComponent(listingId)}/reservation`, { method: "DELETE" });
  },
  changeStatus(listingId: string, status: MarketplaceListingStatus, version: number, buyerMemberId: string | null = null) {
    return mutate<MarketplaceListing>(
      `/api/v1/marketplace/listings/${encodeURIComponent(listingId)}/status`,
      {
        method: "PATCH",
        headers: jsonHeaders,
        body: JSON.stringify({ status, buyerMemberId, version }),
      },
    );
  },
};

export const lostFoundApi = {
  list(input: { kind?: LostFoundAlertKind; animalKind?: LostAnimalKind; q?: string; neighborhoodId?: string; radiusMeters?: number; cursor?: string | null; limit?: number }, signal?: AbortSignal) {
    return listPage<LostFoundAlert>("/api/v1/lost-found/alerts", input, signal);
  },
  detail(alertId: string, signal?: AbortSignal) {
    return apiFetch<LostFoundAlert>(`/api/v1/lost-found/alerts/${encodeURIComponent(alertId)}`, { signal });
  },
  update(alertId: string, input: { animalKind: LostAnimalKind; title: string; description: string; lastSeenAt: string; version: number } & LostFoundPlace) {
    return mutate<LostFoundAlert>(`/api/v1/lost-found/alerts/${encodeURIComponent(alertId)}`, { method: "PUT", headers: jsonHeaders, body: JSON.stringify(input) });
  },
  create(input: {
    kind: LostFoundAlertKind;
    animalKind: LostAnimalKind;
    title: string;
    description: string;
    lastSeenAt: string;
  } & LostFoundPlace) {
    return mutate<LostFoundAlert>("/api/v1/lost-found/alerts", { method: "POST", headers: jsonHeaders, body: JSON.stringify(input) });
  },
  changeStatus(alertId: string, input: { status: LostFoundAlertStatus; resolutionOutcome?: string; closeReason?: string; reopenReason?: string }) {
    return mutate<LostFoundAlert>(`/api/v1/lost-found/alerts/${encodeURIComponent(alertId)}/status`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify(input) });
  },
  sightings(alertId: string, limit = 20, signal?: AbortSignal) {
    return apiFetch<LostFoundSighting[]>(`/api/v1/lost-found/alerts/${encodeURIComponent(alertId)}/sightings?limit=${limit}`, { signal });
  },
  createSighting(alertId: string, input: { seenAt: string; description: string } & LostFoundPlace) {
    return mutate<LostFoundSighting>(`/api/v1/lost-found/alerts/${encodeURIComponent(alertId)}/sightings`, { method: "POST", headers: jsonHeaders, body: JSON.stringify(input) });
  },
  updateSighting(sightingId: string, input: { seenAt: string; description: string; version: number } & LostFoundPlace) {
    return mutate<LostFoundSighting>(`/api/v1/lost-found/sightings/${encodeURIComponent(sightingId)}`, { method: "PUT", headers: jsonHeaders, body: JSON.stringify(input) });
  },
  deleteSighting(sightingId: string) {
    return mutate<void>(`/api/v1/lost-found/sightings/${encodeURIComponent(sightingId)}`, { method: "DELETE" });
  },
  exactLocation(sightingId: string, signal?: AbortSignal) {
    return apiFetch<{ sightingId: string; latitude: number; longitude: number }>(`/api/v1/lost-found/sightings/${encodeURIComponent(sightingId)}/exact-location`, { signal });
  },
};

export type Notice = { id: string; title: string; body: string; pinned: boolean; published: boolean; createdAt: string; updatedAt: string };
export type NoticeInput = Pick<Notice, "title" | "body" | "pinned" | "published">;
export const noticeApi = {
  list(signal?: AbortSignal, pinned = false) { return apiFetch<Notice[]>(`/api/v1/notices${pinned ? "?pinned=true" : ""}`, { signal }); },
  detail(id: string, signal?: AbortSignal) { return apiFetch<Notice>(`/api/v1/notices/${encodeURIComponent(id)}`, { signal }); },
  all(signal?: AbortSignal) { return apiFetch<Notice[]>("/api/admin/notices", { signal }); },
  create(input: NoticeInput) { return mutate<Notice[]>("/api/admin/notices", { method: "POST", headers: jsonHeaders, body: JSON.stringify(input) }); },
  update(id: string, input: NoticeInput) { return mutate<Notice[]>(`/api/admin/notices/${encodeURIComponent(id)}`, { method: "PUT", headers: jsonHeaders, body: JSON.stringify(input) }); },
};

export type Inquiry = { id: string; memberId: string | null; memberNickname: string | null; answer: string | null; answerable: boolean; replyStatus: "WAITING" | "SENT" | "FAILED" | null; kind: "CORRECTION" | "INQUIRY"; title: string; body: string; status: "OPEN" | "REVIEWED" | "REJECTED"; createdAt: string };
export const inquiryApi = {
  create(input: { kind: Inquiry["kind"]; title: string; body: string; replyEmail?: string }) { return mutate<{ id: string }>("/api/corrections", { method: "POST", headers: jsonHeaders, body: JSON.stringify(input) }); },
  list(signal?: AbortSignal) { return apiFetch<Inquiry[]>("/api/admin/corrections", { signal }); },
  handle(id: string, status: "REVIEWED" | "REJECTED", answer?: string) { return mutate<Inquiry>(`/api/admin/corrections/${encodeURIComponent(id)}`, { method: "PATCH", headers: jsonHeaders, body: JSON.stringify({ status, answer }) }); },
  mailAgain(id: string) { return mutate<Inquiry>(`/api/admin/corrections/${encodeURIComponent(id)}/mail`, { method: "POST" }); },
};
type Usage = { label: string; count: number };
export type Dashboard = { membersToday: number; membersThisWeek: number; postsToday: number; postsThisWeek: number; openReports: number; openInquiries: number; mailsLastDay: number; failedMailsLastDay: number; searches: Usage[]; referrers: Usage[]; server: { freeBytes: number; totalBytes: number; lastBackupAt: string | null; lateNotifications: number } };
export const dashboardApi = { get(signal?: AbortSignal) { return apiFetch<Dashboard>("/api/admin/dashboard", { signal }); } };
export type ClientError = { name: string; route: string; place: string | null; times: number; lastAt: string };
export const clientErrorApi = {
  list(signal?: AbortSignal) { return apiFetch<ClientError[]>("/api/admin/client-errors", { signal }); },
  /** The message is left out, because it may repeat what someone wrote. */
  report(error: Error) {
    const place = /([\w.-]+\.[jt]sx?)[^\s:)]*(:\d+:\d+)/.exec(error.stack ?? "");
    mutate("/api/v1/client-errors", { method: "POST", headers: jsonHeaders, body: JSON.stringify({ name: /^[A-Za-z]{1,60}$/.test(error.name) ? error.name : "Error", route: window.location.pathname.slice(0, 200), place: place ? (place[1] + place[2]).slice(-160) : null }) }).catch(() => undefined);
  },
};
/** Usage counts are extra: a failure must not reach the page. */
export const usageApi = {
  search(query: string) { mutate("/api/search/log", { method: "POST", headers: jsonHeaders, body: JSON.stringify({ query, route: "/" }) }).catch(() => undefined); },
  visit(referrerHost: string | null) { mutate("/api/acquisition/events", { method: "POST", headers: jsonHeaders, body: JSON.stringify({ eventName: "VISIT", route: window.location.pathname.slice(0, 200), referrerHost }) }).catch(() => undefined); },
};

export type GuideInput = Pick<LocalResource, "kind" | "title" | "summary" | "content" | "sourceName"> & { sourceUrl: string | null };
export const catalogAdminApi = {
  breeds(signal?: AbortSignal) { return apiFetch<Breed[]>("/api/admin/breeds", { signal }); },
  neighborhoods(signal?: AbortSignal) { return apiFetch<Neighborhood[]>("/api/v1/catalog/neighborhoods", { signal }); },
  /** A path that names an existing item changes it; the list's own path adds one. */
  save(path: string, existing: boolean, input: object) { return mutate<unknown>(`/api/admin/${path}`, { method: existing ? "PUT" : "POST", headers: jsonHeaders, body: JSON.stringify(input) }); },
};
