import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";

function response(body: unknown, status = 200) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: body === undefined ? undefined : { "content-type": "application/json" },
  });
}

const member = {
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
};

afterEach(() => {
  document.cookie = "XSRF-TOKEN=; Max-Age=0; path=/";
  vi.unstubAllGlobals();
});

describe("Adoption journeys", () => {
  it("requires a species and sends the chosen code", async () => {
    const created = { id: "00000000-0000-4000-8000-000000009201", title: "토끼 가족", description: "건강한 토끼", species: "SMALL_ANIMAL", breed: null, status: "OPEN", createdAt: "2026-08-11T00:00:00Z" };
    const fetchMock = vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response(member));
      if (path.endsWith("/api/v1/adoptions")) return Promise.resolve(response(created, 201));
      if (path.endsWith(`/api/v1/adoptions/${created.id}`)) return Promise.resolve(response(created));
      return Promise.resolve(response({ detail: "not found" }, 404));
    });
    vi.stubGlobal("fetch", fetchMock);
    document.cookie = "XSRF-TOKEN=test-token; path=/";

    render(<MemoryRouter initialEntries={["/adoptions/new"]}><App /></MemoryRouter>);

    const species = await screen.findByRole("combobox", { name: /동물 종류/ });
    expect(species).toBeRequired();
    expect(species).toHaveValue("");
    fireEvent.change(screen.getByLabelText("제목"), { target: { value: created.title } });
    fireEvent.change(screen.getByLabelText("설명"), { target: { value: created.description } });
    fireEvent.change(species, { target: { value: "SMALL_ANIMAL" } });
    fireEvent.click(screen.getByRole("button", { name: "입양 글 등록" }));

    expect(await screen.findByRole("heading", { name: created.title })).toBeInTheDocument();
    const create = fetchMock.mock.calls.find(([, init]) => init?.method === "POST");
    expect(JSON.parse(String(create?.[1]?.body))).toMatchObject({ species: "SMALL_ANIMAL" });
  });

  it("shares a contact note with a member who commented", async () => {
    const post = { id: "adoption-1", publisherMemberId: member.id, authorNickname: member.nickname, title: "고양이 가족", description: "순해요", species: "CAT", breed: null, status: "OPEN", createdAt: "2026-08-11T00:00:00Z", version: 0 };
    let partner: string | null = null;
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response(member));
      if (path.endsWith("/api/v1/adoptions/adoption-1")) return Promise.resolve(response(post));
      if (path.endsWith("/api/v1/contact-partners/ADOPTION/adoption-1")) {
        if (init?.method === "PUT") { partner = JSON.parse(String(init.body)).memberId; return Promise.resolve(response(undefined, 204)); }
        return Promise.resolve(response([{ id: "member-2", nickname: "보리네" }]));
      }
      if (path.endsWith("/api/v1/contact-memos/ADOPTION/adoption-1") && partner) return Promise.resolve(response({ partnerNickname: "보리네", body: "", writtenByMe: false, updatedAt: null, version: 0 }));
      return Promise.resolve(response({ detail: "not found" }, 404));
    }));
    document.cookie = "XSRF-TOKEN=test-token; path=/";
    render(<MemoryRouter initialEntries={["/adoptions/adoption-1"]}><App /></MemoryRouter>);

    fireEvent.click(await screen.findByRole("button", { name: "연락할 회원 정하기" }));
    fireEvent.change(await screen.findByLabelText("연락할 회원"), { target: { value: "member-2" } });
    fireEvent.click(screen.getByRole("button", { name: "정하기" }));

    expect(await screen.findByText(/보리네님과 둘만 볼 수 있습니다/)).toBeInTheDocument();
    expect(partner).toBe("member-2");
    expect(screen.getByRole("button", { name: "연락 끝내기" })).toBeInTheDocument();
  });
});
