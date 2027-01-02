import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { BrowserRouter, MemoryRouter, useLocation } from "react-router-dom";
import { afterEach, expect, it, vi } from "vitest";
import App from "./App";

const ID = "00000000-0000-4000-8000-000000009101";
const START = "2027-08-20T10:00";

const FORMS = [
  {
    path: "/marketplace/new", api: "/api/v1/marketplace/listings", submit: "등록", status: 409,
    fields: { "설명": "깨끗합니다", "가격": "10000" },
    message: "예약된 글은 거래 조건을 바꿀 수 없습니다.", next: `/marketplace/${ID}`,
  },
  {
    path: "/lost-found/new", api: "/api/v1/lost-found/alerts", submit: "등록", status: 422,
    choice: "강아지", fields: { "설명": "갈색 푸들", "마지막으로 본 동네": "세종시" },
    message: "글을 올리지 못했습니다. 제목, 설명, 장소, 시각을 확인해 주세요.", next: `/lost-found/${ID}`,
  },
  {
    path: "/care/new", api: "/api/v1/care/requests", submit: "등록", status: 422,
    fields: { "설명": "산책", "장소": "합정동", "시작 시각": START, "종료 시각": "2027-08-20T12:00" },
    message: "요청을 등록하지 못했습니다. 시작 시각이 지금 이후인지, 종료 시각이 시작보다 늦은지 확인해 주세요.", next: `/care/${ID}`,
  },
  {
    path: "/gatherings/new", api: "/api/v1/gatherings", submit: "모임 만들기", status: 422,
    fields: { "설명": "산책", "장소": "한강공원", "일시": START },
    message: "모임을 만들지 못했습니다. 일시와 정원을 확인해 주세요.", next: `/gatherings/${ID}`,
  },
];

const json = (body: unknown, status = 200) =>
  Promise.resolve(new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } }));

function Path() {
  return <output data-testid="path">{useLocation().pathname}</output>;
}

afterEach(() => vi.unstubAllGlobals());

it.each(FORMS)("$path keeps the text after a rejected write, then opens the result", async (form) => {
  let status = form.status;
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
    const path = String(input);
    if (path.endsWith("/api/v1/members/me")) return json({ id: ID, nickname: "회원", role: "MEMBER", pets: [] });
    if (path.endsWith("/api/v1/auth/csrf")) return json({ token: "csrf" });
    if (path.endsWith(form.api) && init?.method === "POST") return json(status < 400 ? { id: ID } : {}, status);
    if (path.endsWith("/neighborhoods")) return json([{ id: ID, slug: "sejong", name: "세종시" }]);
    return json([]);
  }));
  render(<MemoryRouter initialEntries={[form.path]}><App /><Path /></MemoryRouter>);

  fireEvent.change(await screen.findByLabelText("제목"), { target: { value: "적어 둔 제목" } });
  if (form.choice) fireEvent.click(screen.getByRole("radio", { name: form.choice }));
  for (const [label, value] of Object.entries(form.fields)) {
    const field = await screen.findByLabelText<HTMLInputElement | HTMLSelectElement>(label, { selector: "input,select,textarea" });
    const option = field instanceof HTMLSelectElement ? [...field.options].find((item) => item.text === value) : undefined;
    fireEvent.change(field, { target: { value: option?.value ?? value } });
  }
  fireEvent.click(screen.getByRole("button", { name: form.submit }));
  expect(await screen.findByRole("alert")).toHaveTextContent(form.message);
  expect(screen.getByLabelText("제목")).toHaveValue("적어 둔 제목");

  status = 201;
  fireEvent.click(screen.getByRole("button", { name: form.submit }));
  await waitFor(() => expect(screen.getByTestId("path")).toHaveTextContent(new RegExp(`^${form.next}$`)));
});

it("offers no group buy for a new listing, also from its old address", async () => {
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => String(input).endsWith("/api/v1/members/me") ? json({ id: ID, nickname: "회원", role: "MEMBER", pets: [] }) : json([])));
  render(<MemoryRouter initialEntries={["/lounges/breeds/golden/groupbuys/new"]}><App /></MemoryRouter>);
  const kinds = await screen.findByRole("group", { name: "거래 유형" });
  expect(within(kinds).getAllByRole("radio").map((radio) => radio.closest("label")?.textContent)).toEqual(["판매", "대여", "나눔"]);
});

it("goes back to the list it was opened from, with its filters, when a new post is cancelled", async () => {
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => String(input).endsWith("/api/v1/members/me") ? json({ id: ID, nickname: "회원", role: "MEMBER", pets: [] }) : json([])));
  window.history.pushState({ idx: 0 }, "", "/marketplace?kind=RENT");
  const { unmount } = render(<BrowserRouter><App /></BrowserRouter>);
  fireEvent.click(await screen.findByRole("link", { name: "글쓰기" }));
  fireEvent.click(await screen.findByRole("link", { name: "취소" }));
  await waitFor(() => expect(window.location.pathname + window.location.search).toBe("/marketplace?kind=RENT"));
  unmount();
  window.history.replaceState(null, "", "/");
});
