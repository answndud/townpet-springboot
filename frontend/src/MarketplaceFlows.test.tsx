import { fireEvent, render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";

function response(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json" },
  });
}

const listing = {
  id: "0198f342-13d7-7000-8000-000000000301",
  ownerMemberId: "00000000-0000-4000-8000-000000000201",
  kind: "SELL",
  status: "AVAILABLE",
  title: "강아지 이동장",
  description: "깨끗하게 사용했어요.",
  priceKrw: 15000,
  createdAt: "2026-08-10T09:00:00Z",
  updatedAt: "2026-08-10T09:00:00Z",
  version: 0,
};

afterEach(() => {
  document.cookie = "XSRF-TOKEN=; Max-Age=0; path=/";
  vi.unstubAllGlobals();
});

describe("Marketplace journeys", () => {
  it("does not show a zero result count while listings are still loading", async () => {
    let resolveListings!: (value: Response) => void;
    const listingsPending = new Promise<Response>((resolve) => { resolveListings = resolve; });
    const fetchMock = vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("?limit=4")) return Promise.resolve(response([])); // the sidebar's own list
      if (path.includes("/api/v1/marketplace/listings?")) return listingsPending;
      return Promise.resolve(response({}));
    });
    vi.stubGlobal("fetch", fetchMock);

    render(
      <MemoryRouter initialEntries={["/marketplace"]}>
        <App />
      </MemoryRouter>,
    );

    expect(await screen.findByText("거래 목록을 불러오는 중...")).toBeInTheDocument();
    expect(screen.queryByText("0개")).not.toBeInTheDocument();

    resolveListings(response({ items: [listing], nextCursor: null }));
    expect(within(await screen.findByRole("list", { name: "거래 목록" })).getByRole("link", { name: "강아지 이동장" })).toBeInTheDocument();
    expect(screen.getByText("1개")).toBeInTheDocument();
  });

  it("loads the public listing and creates a new listing", async () => {
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.includes("/api/v1/marketplace/listings?") && !init?.method) {
        return Promise.resolve(response({ items: [listing], nextCursor: null }));
      }
      if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf" }));
      if (path.endsWith("/api/v1/marketplace/listings") && init?.method === "POST") {
        return Promise.resolve(response({ ...listing, title: "새 이동장" }, 201));
      }
      if (path.includes("/api/v1/marketplace/listings/")) return Promise.resolve(response(listing));
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({
        id: "00000000-0000-4000-8000-000000000201",
        nickname: "demo-member-1",
        role: "MEMBER",
        bio: null,
        neighborhoodId: null,
        pets: [],
        showPublicPosts: true,
        showPublicComments: true,
        showPublicPets: true,
        showPublicReactions: true,
      }));
      return Promise.resolve(response({}));
    });
    vi.stubGlobal("fetch", fetchMock);
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";

    render(
      <MemoryRouter initialEntries={["/marketplace"]}>
        <App />
      </MemoryRouter>,
    );

    expect(within(await screen.findByRole("list", { name: "거래 목록" })).getByRole("link", { name: "강아지 이동장" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("link", { name: "물품 등록" }));
    expect(await screen.findByRole("heading", { name: "새 거래 글" })).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("거래 유형"), { target: { value: "SELL" } });
    fireEvent.change(screen.getByLabelText("제목"), { target: { value: "새 이동장" } });
    fireEvent.change(screen.getByLabelText("설명"), { target: { value: "새 상품 설명" } });
    fireEvent.change(screen.getByLabelText("가격(원)"), { target: { value: "12000" } });
    fireEvent.click(screen.getByRole("button", { name: "등록" }));

    expect(await screen.findByRole("heading", { name: "강아지 이동장" })).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      "/api/v1/marketplace/listings",
      expect.objectContaining({
        method: "POST",
        headers: expect.objectContaining({ "X-XSRF-TOKEN": "csrf-token" }),
      }),
    );
    expect(fetchMock.mock.calls.filter(([input]) => String(input).endsWith("/api/v1/auth/csrf"))).toHaveLength(0);
  });

  it("lets a member report someone else's listing with a reason", async () => {
    const fetchMock = vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ id: "reader-id", nickname: "독자", role: "MEMBER" }));
      if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf-token" }));
      if (path.endsWith("/api/v1/trust-reports")) return Promise.resolve(response({}, 201));
      if (path.endsWith(`/listings/${listing.id}`)) return Promise.resolve(response(listing));
      return Promise.resolve(response([]));
    });
    vi.stubGlobal("fetch", fetchMock);
    render(<MemoryRouter initialEntries={[`/marketplace/${listing.id}`]}><App /></MemoryRouter>);

    fireEvent.click(await screen.findByRole("button", { name: "신고" }));
    fireEvent.change(screen.getByLabelText("사유"), { target: { value: "SPAM" } });
    fireEvent.click(screen.getByRole("button", { name: "신고 접수" }));

    expect(await screen.findByText("신고 접수 · 운영 검토 예정")).toBeInTheDocument();
    const call = fetchMock.mock.calls.find(([input]) => String(input).endsWith("/api/v1/trust-reports"));
    expect(JSON.parse(String(call?.[1]?.body))).toMatchObject({ targetType: "MARKETPLACE", targetId: listing.id, reason: "SPAM" });
  });

  it("lets the owner delete a finished listing, and says why when the server refuses", async () => {
    document.cookie = "XSRF-TOKEN=csrf; path=/";
    vi.spyOn(window, "confirm").mockReturnValue(true);
    const removed: string[] = [];
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (init?.method === "DELETE") {
        removed.push(path);
        return Promise.resolve(removed.length === 1 ? response({ code: "CONTENT_IN_PROGRESS" }, 409) : new Response(null, { status: 204 }));
      }
      if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf" }));
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ id: listing.ownerMemberId, nickname: "나", role: "MEMBER", bio: null, neighborhoodId: null, pets: [], showPublicPosts: true, showPublicComments: true }));
      if (path.endsWith(`/api/v1/marketplace/listings/${listing.id}`)) return Promise.resolve(response({ ...listing, status: "COMPLETED" }));
      return Promise.resolve(response({ items: [], nextCursor: null }));
    }));
    render(<MemoryRouter initialEntries={[`/marketplace/${listing.id}`]}><App /></MemoryRouter>);

    fireEvent.click(await screen.findByRole("button", { name: "삭제" }));
    expect(await screen.findByText(/먼저 취소하거나 완료한 뒤/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "삭제" }));
    expect(await screen.findByRole("heading", { name: /거래/, level: 1 })).toBeInTheDocument();
    expect(removed).toEqual(Array(2).fill(`/api/v1/contents/MARKETPLACE/${listing.id}`));
  });
});
