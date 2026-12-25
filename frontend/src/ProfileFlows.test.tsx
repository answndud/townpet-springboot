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

const neighborhoodId = "00000000-0000-4000-8000-000000000101";
const member = {
  id: "00000000-0000-4000-8000-000000000201",
  nickname: "demo-member-1",
  role: "MEMBER",
  bio: "이전 소개",
  neighborhoodId,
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

describe("Profile journeys", () => {
  it("shows a new bio from onboarding on the profile and does not send it back", async () => {
    let stored = member;
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/catalog/neighborhoods")) {
        return Promise.resolve(response([{ id: neighborhoodId, slug: "mangwon", name: "망원동" }]));
      }
      if (path.endsWith("/api/v1/members/me/onboarding")) {
        stored = { ...stored, bio: "새 소개" };
        return Promise.resolve(response(stored));
      }
      if (path.endsWith("/api/v1/members/me/profile")) {
        stored = { ...stored, showPublicPosts: false };
        return Promise.resolve(response(stored));
      }
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response(member));
      return Promise.resolve(response({ detail: `${init?.method} ${path}` }, 404));
    });
    vi.stubGlobal("fetch", fetchMock);
    document.cookie = "XSRF-TOKEN=test-token; path=/";

    render(<MemoryRouter initialEntries={["/onboarding"]}><App /></MemoryRouter>);

    fireEvent.change(await screen.findByDisplayValue("이전 소개"), { target: { value: "새 소개" } });
    fireEvent.click(screen.getByRole("button", { name: "설정 저장" }));
    fireEvent.click(await screen.findByRole("link", { name: "프로필 보기" }));

    expect(await screen.findByRole("heading", { name: "demo-member-1님의 프로필" })).toBeInTheDocument();
    expect(screen.getByText("새 소개")).toBeInTheDocument();
    fireEvent.click(screen.getByLabelText("게시글 공개"));
    fireEvent.click(screen.getByRole("button", { name: "공개 범위 저장" }));
    expect(await screen.findByText("공개 범위가 저장되었습니다.")).toBeInTheDocument();

    const update = fetchMock.mock.calls.find(([input]) => String(input).endsWith("/api/v1/members/me/profile"));
    expect(JSON.parse(String(update?.[1]?.body))).not.toHaveProperty("bio");

    fireEvent.click(screen.getByRole("link", { name: "내 동네 설정" }));
    expect(await screen.findByDisplayValue("새 소개")).toBeInTheDocument();
  });
});
