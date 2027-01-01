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
        return Promise.resolve(response([
          { id: "busan-1", slug: "busan-junggu", name: "부산 중구" }, { id: "busan-2", slug: "busan-seogu", name: "부산 서구" },
          { id: neighborhoodId, slug: "seoul-mangwon", name: "서울 망원구" },
        ]));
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

    // The saved neighborhood shows its province; another one is chosen in two steps.
    expect(await screen.findByDisplayValue("망원구")).toBeInTheDocument();
    fireEvent.change(screen.getByRole("combobox", { name: "대표 동네 (선택)" }), { target: { value: "부산" } });
    expect(screen.queryByRole("option", { name: "망원구" })).not.toBeInTheDocument();
    fireEvent.change(screen.getByRole("combobox", { name: "시·군·구" }), { target: { value: "busan-1" } });
    expect(screen.getByRole("combobox", { name: "대표 동네 (선택)" })).toHaveValue("부산");
    fireEvent.change(await screen.findByDisplayValue("이전 소개"), { target: { value: "새 소개" } });
    fireEvent.click(screen.getByRole("button", { name: "설정 저장" }));
    fireEvent.click(await screen.findByRole("link", { name: "프로필 보기" }));

    expect(await screen.findByRole("heading", { name: "demo-member-1님의 프로필" })).toBeInTheDocument();
    expect(screen.getByText("새 소개")).toBeInTheDocument();
    fireEvent.click(screen.getByLabelText("게시글 공개"));
    fireEvent.click(screen.getByRole("button", { name: "공개 범위 저장" }));
    expect(await screen.findByText("공개 범위가 저장되었습니다.")).toBeInTheDocument();

    const onboarding = fetchMock.mock.calls.find(([input]) => String(input).endsWith("/api/v1/members/me/onboarding"));
    expect(JSON.parse(String(onboarding?.[1]?.body))).toHaveProperty("neighborhoodId", "busan-1");
    const update = fetchMock.mock.calls.find(([input]) => String(input).endsWith("/api/v1/members/me/profile"));
    expect(JSON.parse(String(update?.[1]?.body))).not.toHaveProperty("bio");

    fireEvent.click(screen.getByRole("link", { name: "내 동네 설정" }));
    expect(await screen.findByDisplayValue("새 소개")).toBeInTheDocument();
  });

  it("says why an unnamed pet cannot be saved, then goes back to the list it came from", async () => {
    let stored: object = { ...member, neighborhoodId: null, pets: [] };
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/catalog/neighborhoods")) return Promise.resolve(response([{ id: neighborhoodId, slug: "seoul-mangwon", name: "서울 망원구" }]));
      if (path.endsWith("/api/v1/members/me/onboarding")) { stored = { ...stored, neighborhoodId }; return Promise.resolve(response(stored)); }
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response(stored));
      return Promise.resolve(response({ items: [], nextCursor: null }));
    }));
    document.cookie = "XSRF-TOKEN=test-token; path=/";
    render(<MemoryRouter initialEntries={["/care"]}><App /></MemoryRouter>);

    fireEvent.click(await screen.findByRole("link", { name: "내 동네 정하기" }));
    fireEvent.change(await screen.findByRole("combobox", { name: "대표 동네 (선택)" }), { target: { value: "서울" } });
    fireEvent.click(screen.getByRole("button", { name: "반려동물 추가" }));
    fireEvent.click(screen.getByRole("button", { name: "설정 저장" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("이름이 빈 반려동물이 있습니다.");
    fireEvent.click(screen.getByRole("button", { name: "반려동물 1 삭제" }));
    fireEvent.click(screen.getByRole("button", { name: "설정 저장" }));

    expect(await screen.findByRole("button", { name: "내 동네만" })).toHaveAttribute("aria-pressed", "true");
  });

  it("asks the member to end open activities, then deletes the account with the password", async () => {
    let openActivities = [{ kind: "MARKETPLACE_LISTING", id: "listing-1", title: "캣타워 나눔" }];
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/auth/account-deletion")) {
        return Promise.resolve(init?.method === "POST" ? response(undefined, 204) : response({ openActivities }));
      }
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response(member));
      return Promise.resolve(response({ detail: path }, 404));
    });
    vi.stubGlobal("fetch", fetchMock);
    document.cookie = "XSRF-TOKEN=test-token; path=/";

    render(<MemoryRouter initialEntries={["/profile"]}><App /></MemoryRouter>);

    fireEvent.click(await screen.findByRole("button", { name: "회원 탈퇴" }));
    expect(await screen.findByRole("link", { name: "거래: 캣타워 나눔" })).toHaveAttribute("href", "/marketplace/listing-1");
    expect(screen.queryByLabelText("비밀번호 확인")).not.toBeInTheDocument();

    openActivities = [];
    fireEvent.click(screen.getByRole("button", { name: "다시 확인" }));
    fireEvent.change(await screen.findByLabelText("비밀번호 확인"), { target: { value: "Harbor-lamp-27" } });
    fireEvent.click(screen.getByRole("button", { name: "탈퇴하기" }));

    expect(await screen.findByText("탈퇴했습니다. 그동안 이용해 주셔서 고맙습니다.")).toBeInTheDocument();
    const sent = fetchMock.mock.calls.find(([input, init]) => String(input).endsWith("/api/v1/auth/account-deletion") && init?.method === "POST");
    expect(JSON.parse(String(sent?.[1]?.body))).toEqual({ password: "Harbor-lamp-27" });
  });
});
