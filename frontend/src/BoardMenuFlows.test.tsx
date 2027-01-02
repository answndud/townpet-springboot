import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, expect, it, vi } from "vitest";
import App from "./App";

const TOWN = { id: "00000000-0000-4000-8000-000000000101", slug: "gyeongnam-goseonggun", name: "경남 고성군" };
const feedItem = (type: string, title: string) => ({
  id: title, kind: type.endsWith("_REVIEW") ? "PUBLICATION" : type, type, title, body: "", authorId: null, neighborhoodId: null,
  status: "ACTIVE", lifecycle: "ACTIVE", createdAt: "2027-01-01T00:00:00Z", updatedAt: "2027-01-01T00:00:00Z", version: 0, href: `/x/${title}`,
});
const response = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

let fetchMock: ReturnType<typeof vi.fn<typeof fetch>>;
beforeEach(() => {
  sessionStorage.clear();
  localStorage.clear();
  fetchMock = vi.fn<typeof fetch>((input) => {
    const path = String(input);
    if (path.endsWith("/members/me")) return Promise.resolve(response({}, 401));
    if (path.endsWith(`/neighborhoods/${TOWN.slug}`)) return Promise.resolve(response(TOWN));
    if (path.includes(`/discovery/neighborhoods/${TOWN.id}`)) return Promise.resolve(response({ items: [feedItem("GATHERING", "군립공원 산책"), feedItem("MARKETPLACE", "이동장 나눔")], page: { nextCursor: null, hasNext: false } }));
    if (path.includes("/discovery")) return Promise.resolve(response({ items: [feedItem("FOOD_REVIEW", "연어 사료 한 달")], page: { nextCursor: null, hasNext: false } }));
    return Promise.resolve(response([]));
  });
  vi.stubGlobal("fetch", fetchMock);
});

const open = (path: string) => render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>);
const boards = () => within(screen.getByRole("navigation", { name: "게시판" }));

it("keeps the animals behind one menu, which closes after a choice and on Escape", async () => {
  open("/lost-found");
  const button = boards().getByRole("button", { name: "동물" });
  expect(boards().queryByRole("link", { name: "강아지" })).not.toBeInTheDocument();

  fireEvent.click(button);
  expect(["강아지", "고양이", "새", "파충류", "소동물", "물고기", "곤충"].map((name) => boards().getByRole("link", { name }))).toHaveLength(7);
  boards().getByRole("link", { name: "새" }).focus();
  fireEvent.keyDown(document, { key: "Escape" });
  expect(boards().queryByRole("link", { name: "강아지" })).not.toBeInTheDocument();
  expect(button).toHaveFocus();

  fireEvent.click(button);
  fireEvent.click(boards().getByRole("link", { name: "고양이" }));
  await waitFor(() => expect(button).toHaveClass("current"));
  expect(button).toHaveAttribute("aria-expanded", "false");
});

it("opens under the mouse, and a click there does not close it again", () => {
  open("/lost-found");
  const button = boards().getByRole("button", { name: "리뷰" });
  const menu = button.parentElement!;
  const mouse = (type: string) => Object.assign(new MouseEvent(type, { bubbles: true }), { pointerType: "mouse" });
  fireEvent(menu, mouse("pointerover"));
  expect(button).toHaveAttribute("aria-expanded", "true");
  fireEvent.click(button);
  expect(boards().getByRole("link", { name: "병원 리뷰" })).toHaveAttribute("href", "/hospital-reviews");
  fireEvent(menu, mouse("pointerout"));
  expect(button).toHaveAttribute("aria-expanded", "false");
});

it("lists the reviews of one kind and starts a review of that kind", async () => {
  open("/reviews?kind=food");
  expect(await screen.findByRole("link", { name: "연어 사료 한 달" })).toBeInTheDocument();
  expect(fetchMock).toHaveBeenCalledWith("/api/v1/discovery?limit=20&type=FOOD_REVIEW", expect.anything());
  expect(boards().getByRole("button", { name: "리뷰" })).toHaveClass("current");
  fireEvent.click(await screen.findByRole("link", { name: "리뷰 쓰기" }));
  expect(await screen.findByRole("radio", { name: "사료" })).toBeChecked();
});

it("asks what a review is about before it is sent", async () => {
  open("/guest/posts/new?board=reviews");
  fireEvent.change(await screen.findByLabelText("제목"), { target: { value: "좋았어요" } });
  fireEvent.click(screen.getByRole("button", { name: "비회원으로 등록" }));
  expect(await screen.findByText(/리뷰 종류를 골라 주세요/)).toBeInTheDocument();
  expect(fetchMock.mock.calls.some(([, init]) => init?.method === "POST")).toBe(false);
});

it("shows every kind of post of a town in one list", async () => {
  open(`/towns/${TOWN.slug}`);
  const list = within(await screen.findByRole("list", { name: "경남 고성군 글 목록" }));
  expect(list.getAllByRole("listitem").map((row) => row.textContent)).toEqual([expect.stringContaining("모임"), expect.stringContaining("거래")]);
  expect(list.getByRole("link", { name: "이동장 나눔" })).toBeInTheDocument();
});
