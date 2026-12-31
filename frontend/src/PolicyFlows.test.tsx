import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, expect, it, vi } from "vitest";
import AdminPoliciesPage from "./AdminPoliciesPage";
import LegalPage from "./LegalPage";

const json = (body: unknown) => Promise.resolve(new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } }));

afterEach(() => vi.unstubAllGlobals());

it("shows the published policy with its headings and lists", async () => {
  const fetchMock = vi.fn<typeof fetch>(() => json({ title: "개인정보 처리방침", body: "첫 문단\n\n## 보관 기간\n\n- 검색어: 30일\n- 메일: 7일", publishedAt: null }));
  vi.stubGlobal("fetch", fetchMock);
  render(<MemoryRouter initialEntries={["/privacy"]}><LegalPage /></MemoryRouter>);

  expect(await screen.findByRole("heading", { name: "보관 기간", level: 2 })).toBeInTheDocument();
  expect(screen.getAllByRole("listitem").map((item) => item.textContent)).toEqual(["검색어: 30일", "메일: 7일"]);
  expect(String(fetchMock.mock.calls[0][0])).toBe("/api/v1/policies/PRIVACY");
});

it("publishes a saved draft only when no value is left open", async () => {
  let draft = { key: "TERMS", title: "이용약관", body: "문의: [확인 필요: 이메일]", updatedAt: "2026-12-31T00:00:00Z", publishedAt: null, published: false };
  const fetchMock = vi.fn<typeof fetch>((input, init) => {
    if (init?.method === "PUT") draft = { ...draft, ...JSON.parse(String(init.body)) };
    if (init?.method === "POST") draft = { ...draft, published: true };
    return json(String(input).endsWith("/csrf") ? { token: "csrf" } : draft);
  });
  vi.stubGlobal("fetch", fetchMock);
  vi.stubGlobal("confirm", () => true);
  render(<MemoryRouter><AdminPoliciesPage /></MemoryRouter>);

  expect(await screen.findByRole("button", { name: "공개하기" })).toBeDisabled();
  fireEvent.change(screen.getByLabelText("본문"), { target: { value: "문의: 문의하기 화면" } });
  expect(screen.getByRole("button", { name: "공개하기" })).toBeDisabled();
  fireEvent.click(screen.getByRole("button", { name: "초안 저장" }));
  await waitFor(() => expect(screen.getByRole("button", { name: "공개하기" })).toBeEnabled());
  fireEvent.click(screen.getByRole("button", { name: "공개하기" }));

  expect(await screen.findByText("공개했습니다.")).toBeInTheDocument();
  expect(fetchMock.mock.calls.some(([input, init]) => init?.method === "POST" && String(input).endsWith("/api/admin/policies/TERMS/publish"))).toBe(true);
});
