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
