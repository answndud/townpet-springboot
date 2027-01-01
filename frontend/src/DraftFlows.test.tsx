import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, expect, it, vi } from "vitest";
import App from "./App";
import { clearDrafts } from "./utils/draft";

const reply = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

afterEach(() => {
  clearDrafts();
  vi.unstubAllGlobals();
});

it("keeps an unsaved post for its writer until the post is saved", async () => {
  let memberId = "00000000-0000-4000-8000-000000000201";
  let saveStatus = 503;
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
    const path = String(input);
    if (path.endsWith("/api/v1/members/me")) return Promise.resolve(reply({ id: memberId, nickname: "나", role: "MEMBER", pets: [] }));
    if (path.endsWith("/api/v1/auth/csrf")) return Promise.resolve(reply({ token: "t" }));
    if (path.endsWith("/api/v1/publications") && init?.method === "POST") return Promise.resolve(reply({ id: "0198f342-13d7-7000-8000-000000000001" }, saveStatus));
    return Promise.resolve(reply({ items: [] }));
  }));
  const open = async () => {
    cleanup();
    render(<MemoryRouter initialEntries={["/posts/new"]}><App /></MemoryRouter>);
    return await screen.findByLabelText<HTMLInputElement>("제목");
  };

  fireEvent.change(await open(), { target: { value: "산책 친구" } });
  fireEvent.change(screen.getByLabelText("본문"), { target: { value: "같이 걸어요" } });
  expect((await open()).value).toBe("산책 친구");
  fireEvent.click(screen.getByRole("button", { name: "등록" }));
  expect(await screen.findByText(/잠시 뒤 다시 저장해 주세요/)).toBeInTheDocument();

  const writer = memberId;
  memberId = "00000000-0000-4000-8000-000000000202";
  expect((await open()).value).toBe("");

  memberId = writer;
  saveStatus = 201;
  expect((await open()).value).toBe("산책 친구");
  expect(screen.getByLabelText("본문")).toHaveValue("같이 걸어요");
  fireEvent.click(screen.getByRole("button", { name: "등록" }));
  await waitFor(() => expect(screen.queryByLabelText("제목")).not.toBeInTheDocument());
  expect((await open()).value).toBe("");
});

it("brings back the board, the animal and the kind with the text, but keeps none of them alone", async () => {
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => Promise.resolve(String(input).endsWith("/api/v1/members/me") ? reply({ id: "00000000-0000-4000-8000-000000000201", nickname: "나", role: "MEMBER", pets: [] }) : reply([]))));
  const open = async (path: string) => {
    cleanup();
    render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>);
    return await screen.findByLabelText<HTMLInputElement>("제목");
  };
  await open("/posts/new");
  fireEvent.change(screen.getByLabelText("분류"), { target: { value: "QA_QUESTION" } });
  await open("/posts/new");
  expect(screen.getByLabelText("분류")).toHaveValue("FREE_BOARD");

  fireEvent.change(screen.getByLabelText("분류"), { target: { value: "QA_QUESTION" } });
  fireEvent.click(screen.getByLabelText("고양이"));
  fireEvent.change(screen.getByLabelText("제목"), { target: { value: "질문 있어요" } });
  await open("/posts/new");
  expect(screen.getByLabelText("분류")).toHaveValue("QA_QUESTION");
  expect(screen.getByLabelText("고양이")).toBeChecked();

  fireEvent.change(await open("/marketplace/new"), { target: { value: "하네스" } });
  fireEvent.change(screen.getByLabelText("거래 유형"), { target: { value: "RENT" } });
  expect((await open("/marketplace/new")).value).toBe("하네스");
  expect(screen.getByLabelText("거래 유형")).toHaveValue("RENT");
});

it("goes on with a guest's text after signing in", async () => {
  let signedIn = false;
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => {
    if (String(input).endsWith("/api/v1/members/me")) return Promise.resolve(signedIn ? reply({ id: "00000000-0000-4000-8000-000000000201", nickname: "나", role: "MEMBER", pets: [] }) : reply({}, 401));
    return Promise.resolve(reply({ items: [] }));
  }));
  render(<MemoryRouter initialEntries={["/guest/posts/new?animal=cat"]}><App /></MemoryRouter>);
  fireEvent.change(await screen.findByLabelText("제목"), { target: { value: "비회원으로 쓰던 글" } });
  expect(screen.getByRole("link", { name: "로그인하고 쓰기" })).toHaveAttribute("href", "/login?next=%2Fposts%2Fnew%3Fanimal%3Dcat");

  cleanup();
  signedIn = true;
  render(<MemoryRouter initialEntries={["/posts/new?animal=cat"]}><App /></MemoryRouter>);
  expect(await screen.findByLabelText("제목")).toHaveValue("비회원으로 쓰던 글");
  expect(Object.keys(sessionStorage).filter((name) => name.includes("draft"))).toEqual([]);
});
