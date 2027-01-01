import { fireEvent, render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";

afterEach(() => vi.unstubAllGlobals());

describe("Animal community journeys", () => {

  it("offers a write action and available engagement data on the common-board feed", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => {
      if (String(input).endsWith("/api/v1/members/me")) {
        return Promise.resolve(new Response(JSON.stringify({ detail: "Unauthorized" }), { status: 401 }));
      }
      if (/\/(gatherings|listings|alerts)\?/.test(String(input))) return Promise.resolve(new Response("{}", { status: 200, headers: { "content-type": "application/json" } }));
      return Promise.resolve(new Response(JSON.stringify({
        items: [{ id: "common-post", kind: "PUBLICATION", type: "FREE_BOARD", title: "동네 산책 코스", body: "내용", authorId: null, neighborhoodId: null, status: "ACTIVE", lifecycle: "ACTIVE", createdAt: "2026-08-12T08:00:00Z", updatedAt: "2026-08-12T08:00:00Z", version: 0, href: "/posts/common-post", recommendationCount: 3 }],
        page: { nextCursor: null, hasNext: false },
      }), { status: 200, headers: { "content-type": "application/json" } }));
    }));

    render(<MemoryRouter initialEntries={["/boards/all"]}><App /></MemoryRouter>);

    expect(await screen.findByRole("link", { name: "동네 산책 코스" })).toBeInTheDocument();
    expect(await within(screen.getByRole("main")).findByRole("link", { name: "글쓰기" })).toHaveAttribute("href", "/guest/posts/new");
    expect(screen.getByRole("link", { name: "동네 산책 코스" }).closest("li")).toHaveTextContent("추천 3");
  });

  it("does not present an anonymous publication as an operations-team post", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => {
      if (String(input).endsWith("/api/v1/members/me")) {
        return Promise.resolve(new Response(JSON.stringify({ detail: "Unauthorized" }), { status: 401 }));
      }
      return Promise.resolve(new Response(JSON.stringify({
        items: [{ id: "guest-post", kind: "PUBLICATION", type: "FREE_BOARD", title: "익명 질문", body: "내용", authorId: null, neighborhoodId: null, animalCode: "DOG", status: "ACTIVE", lifecycle: "ACTIVE", createdAt: "2026-08-12T08:00:00Z", updatedAt: "2026-08-12T08:00:00Z", version: 0, href: "/posts/guest-post" }],
        page: { nextCursor: null, hasNext: false }, animalCode: "dog", board: "free",
      }), { status: 200, headers: { "content-type": "application/json" } }));
    }));

    render(<MemoryRouter initialEntries={["/animals/dog/free"]}><App /></MemoryRouter>);

    expect(await screen.findByText("비회원")).toBeInTheDocument();
    expect(screen.queryByText("운영팀")).not.toBeInTheDocument();
  });

  it("opens the canonical marketplace from its common-board alias", async () => {
    const fetchMock = vi.fn<typeof fetch>(input => String(input).endsWith("/api/v1/members/me")
      ? Promise.resolve(new Response(JSON.stringify({detail:"Unauthorized"}), {status:401}))
      : Promise.resolve(new Response(JSON.stringify({items:[{id:"market-post",title:"강아지 용품 거래",description:"판매 설명",kind:"SELL",status:"AVAILABLE",priceKrw:12000,createdAt:"2026-08-12T08:00:00Z",version:0}],nextCursor:null}), {status:200,headers:{"content-type":"application/json"}})));
    vi.stubGlobal("fetch",fetchMock);
    render(<MemoryRouter initialEntries={["/boards/marketplace?q=용품&searchField=TITLE"]}><App /></MemoryRouter>);
    expect(await screen.findByRole("heading",{name:"동네 거래"})).toBeInTheDocument();
    const list = await screen.findByRole("list",{name:"거래 목록"});
    expect(within(list).getByRole("link",{name:"강아지 용품 거래"})).toBeInTheDocument();
    expect(within(list).getByText("12,000원")).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith("/api/v1/marketplace/listings?limit=30&q=%EC%9A%A9%ED%92%88&searchField=TITLE",expect.objectContaining({credentials:"include"}));
  });

  it("says how many people keep a gathering from getting smaller", async () => {
    document.cookie = "XSRF-TOKEN=csrf-token; path=/";
    const json = (body: unknown, status = 200) => Promise.resolve(new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } }));
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/auth/csrf")) return json({ token: "csrf-token" });
      if (path.endsWith("/api/v1/members/me")) return json({ id: "me", email: "me@example.test", nickname: "나", role: "MEMBER" });
      if (init?.method === "PUT") return json({ status: 409, code: "CAPACITY_TAKEN", taken: 3 }, 409);
      if (path.endsWith("/api/v1/gatherings/walk")) return json({ id: "walk", hostMemberId: "me", title: "저녁 산책", description: "같이 걸어요", location: "공원", startsAt: "2099-01-01T10:00:00Z", capacity: 8, participantCount: 3, joined: false, status: "ACTIVE", version: 0 });
      return json([]);
    }));
    render(<MemoryRouter initialEntries={["/gatherings/walk/edit"]}><App /></MemoryRouter>);
    fireEvent.change(await screen.findByLabelText("정원"), { target: { value: "2" } });
    fireEvent.click(screen.getByRole("button", { name: "수정 저장" }));
    expect(await screen.findByText(/이미 3명이 정해져 있어/)).toBeInTheDocument();
  });

  it.each([["example-host", 1, false], ["real-host", 1, true], ["real-host", 8, true]])("takes sign-ups for the gathering of %s with %i of 8 people", async (hostMemberId, participantCount, real) => {
    const json = (body: unknown, status = 200) => Promise.resolve(new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } }));
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return json({ id: "me", email: "me@example.test", nickname: "나", role: "MEMBER" });
      if (path.endsWith("/api/v1/example-members")) return json({ ids: ["example-host"] });
      if (path.endsWith("/api/v1/gatherings/walk")) return json({ id: "walk", hostMemberId, title: "저녁 산책", description: "같이 걸어요", location: "공원", startsAt: "2099-01-01T10:00:00Z", capacity: 8, participantCount, joined: false, status: "ACTIVE", version: 0 });
      return json([]);
    }));

    render(<MemoryRouter initialEntries={["/gatherings/walk"]}><App /></MemoryRouter>);

    if (real && participantCount === 8) {
      expect(await screen.findByRole("button", { name: "정원이 찼습니다" })).toBeDisabled();
    } else if (real) {
      expect(await screen.findByRole("button", { name: "참여하기" })).toBeInTheDocument();
    } else {
      expect(await screen.findByRole("heading", { level: 1, name: "저녁 산책" })).toBeInTheDocument();
      expect(screen.getByRole("note")).toHaveTextContent("예시로 올린 글이라 신청을 받지 않습니다.");
      expect(screen.queryByRole("button", { name: "참여하기" })).not.toBeInTheDocument();
    }
  });
});
