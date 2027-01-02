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
    fireEvent.click(within(screen.getByRole("main")).getByRole("link", { name: "글쓰기" }));
    expect(await screen.findByRole("heading", { name: "거래 글쓰기" })).toBeInTheDocument();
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

  it("shows a visitor the posts of the neighborhood chosen in the menu", async () => {
    const town = { id: "00000000-0000-4000-8000-000000000101", slug: "seoul-mapogu", name: "서울 마포구" };
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({}, 401));
      if (path.endsWith("/api/v1/catalog/neighborhoods")) return Promise.resolve(response([town]));
      if (path.endsWith("/neighborhoods/seoul-mapogu")) return Promise.resolve(response(town));
      if (path.includes(`neighborhoodId=${town.id}`)) return Promise.resolve(response({ items: [listing], nextCursor: null }));
      return Promise.resolve(response({ items: [], nextCursor: null }));
    }));
    render(<MemoryRouter initialEntries={["/towns/seoul-mapogu/marketplace"]}><App /></MemoryRouter>);

    fireEvent.click(within(await screen.findByRole("list", { name: "서울 마포구 게시판" })).getByRole("link", { name: "동네 거래" }));
    expect(await screen.findByRole("list", { name: "거래 목록" })).toHaveTextContent(listing.title);
    fireEvent.click(await screen.findByRole("button", { name: "서울 마포구만" }));
    expect(await screen.findByText("등록된 물품이 없습니다.")).toBeInTheDocument();
  });

  it("narrows the list to the member's neighborhood and offers it for a new listing", async () => {
    const neighborhoodId = "00000000-0000-4000-8000-000000000101";
    const member = { id: "00000000-0000-4000-8000-000000000201", nickname: "demo-member-1", role: "MEMBER", bio: null, neighborhoodId, pets: [], showPublicPosts: true, showPublicComments: true, showPublicPets: true, showPublicReactions: true };
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response(member));
      if (path.endsWith("/api/v1/catalog/neighborhoods")) return Promise.resolve(response([{ id: neighborhoodId, slug: "seoul-mapogu", name: "서울 마포구" }, { id: "other", slug: "seoul-jongnogu", name: "서울 종로구" }]));
      if (path.includes(`neighborhoodId=${neighborhoodId}`)) return Promise.resolve(response({ items: [], nextCursor: null }));
      if (path.includes("/api/v1/marketplace/listings?")) return Promise.resolve(response({ items: [listing], nextCursor: null }));
      if (path.endsWith("/api/v1/marketplace/listings") && init?.method === "POST") return Promise.resolve(response(listing, 201));
      if (path.includes("/api/v1/marketplace/listings/")) return Promise.resolve(response(listing));
      return Promise.resolve(response({}));
    });
    vi.stubGlobal("fetch", fetchMock);
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";
    render(<MemoryRouter initialEntries={["/marketplace"]}><App /></MemoryRouter>);

    fireEvent.click(await screen.findByRole("button", { name: "내 동네만" }));
    expect(await screen.findByText("내 동네로 올린 물품이 없습니다.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "내 동네만" }));
    expect(await screen.findByRole("list", { name: "거래 목록" })).toBeInTheDocument();

    fireEvent.click(within(screen.getByRole("main")).getByRole("link", { name: "글쓰기" }));
    expect(await screen.findByRole("combobox", { name: "시·군·구" })).toHaveValue(neighborhoodId);
    fireEvent.change(screen.getByLabelText("제목"), { target: { value: "새 이동장" } });
    fireEvent.change(screen.getByLabelText("설명"), { target: { value: "설명" } });
    fireEvent.change(screen.getByLabelText("가격(원)"), { target: { value: "12000" } });
    const posts = () => fetchMock.mock.calls.filter(([input, init]) => String(input).endsWith("/marketplace/listings") && init?.method === "POST");
    // A province without a city is not sent as "no neighborhood".
    fireEvent.change(screen.getByRole("combobox", { name: "시·군·구" }), { target: { value: "" } });
    fireEvent.click(screen.getByRole("button", { name: "등록" }));
    expect(posts()).toHaveLength(0);
    fireEvent.change(screen.getByRole("combobox", { name: "동네 (선택)" }), { target: { value: "" } });
    fireEvent.click(screen.getByRole("button", { name: "등록" }));
    await vi.waitFor(() => expect(posts()).toHaveLength(1));
    expect(JSON.parse(String(posts()[0][1]?.body))).toMatchObject({ neighborhoodId: null });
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

    expect(await screen.findByText("신고를 접수했습니다. 운영자가 확인합니다.")).toBeInTheDocument();
    const call = fetchMock.mock.calls.find(([input]) => String(input).endsWith("/api/v1/trust-reports"));
    expect(JSON.parse(String(call?.[1]?.body))).toMatchObject({ targetType: "MARKETPLACE", targetId: listing.id, reason: "SPAM" });
  });

  it("reserves a listing for a member who commented", async () => {
    document.cookie = "XSRF-TOKEN=csrf; path=/";
    const sent: unknown[] = [];
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (init?.method === "PATCH") { sent.push(JSON.parse(String(init.body))); return Promise.resolve(response(listing)); }
      if (path.endsWith("/possible-buyers")) return Promise.resolve(response([{ id: "buyer-id", nickname: "살사람" }]));
      if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(response({ token: "csrf" }));
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ id: listing.ownerMemberId, nickname: "나", role: "MEMBER" }));
      if (path.endsWith(`/api/v1/marketplace/listings/${listing.id}`)) return Promise.resolve(response(listing));
      return Promise.resolve(response({ items: [], nextCursor: null }));
    }));
    render(<MemoryRouter initialEntries={[`/marketplace/${listing.id}`]}><App /></MemoryRouter>);

    fireEvent.click(await screen.findByRole("button", { name: "예약 처리" }));
    fireEvent.change(await screen.findByLabelText("거래 상대"), { target: { value: "buyer-id" } });
    fireEvent.click(screen.getByRole("button", { name: "예약하기" }));
    await vi.waitFor(() => expect(sent).toEqual([{ status: "RESERVED", buyerMemberId: "buyer-id", version: listing.version }]));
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
