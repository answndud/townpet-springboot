import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, expect, it, vi } from "vitest";
import AdminPoliciesPage from "./AdminPoliciesPage";
import LegalPage from "./LegalPage";
import LoginPage from "./LoginPage";
import ContactPage from "./ContactPage";
import { AuthProvider } from "./auth/AuthContext";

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
  render(<MemoryRouter><AuthProvider><AdminPoliciesPage /></AuthProvider></MemoryRouter>);

  expect(await screen.findByRole("button", { name: "공개하기" })).toBeDisabled();
  // The draft fills the field just after the page appears, and would replace an earlier edit.
  await waitFor(() => expect(screen.getByLabelText("본문")).toHaveValue("문의: [확인 필요: 이메일]"));
  fireEvent.change(screen.getByLabelText("본문"), { target: { value: "문의: 문의하기 화면" } });
  expect(screen.getByRole("button", { name: "공개하기" })).toBeDisabled();
  fireEvent.click(screen.getByRole("button", { name: "초안 저장" }));
  await waitFor(() => expect(screen.getByRole("button", { name: "공개하기" })).toBeEnabled());
  fireEvent.click(screen.getByRole("button", { name: "공개하기" }));

  expect(await screen.findByText("공개했습니다.")).toBeInTheDocument();
  expect(fetchMock.mock.calls.some(([input, init]) => init?.method === "POST" && String(input).endsWith("/api/admin/policies/TERMS/publish"))).toBe(true);
});

it("leads from the operating rules to the inquiry form", async () => {
  const fetchMock = vi.fn<typeof fetch>(() => json({ title: "운영 원칙", body: "## 신고하면\n\n- 확인합니다.", publishedAt: null }));
  vi.stubGlobal("fetch", fetchMock);
  render(<MemoryRouter initialEntries={["/rules"]}><LegalPage /></MemoryRouter>);

  expect(await screen.findByRole("link", { name: "문의하기" })).toHaveAttribute("href", "/contact");
  expect(String(fetchMock.mock.calls[0][0])).toBe("/api/v1/policies/RULES");
});

it("shows a suspended member the rules and how to object", async () => {
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => String(input).endsWith("/csrf") ? json({ token: "csrf" })
    : Promise.resolve(new Response(JSON.stringify({ status: 403, code: "ACCOUNT_SUSPENDED", suspendedUntil: null, suspensionReason: "도배" }), { status: 403, headers: { "content-type": "application/problem+json" } }))));
  render(<MemoryRouter><LoginPage /></MemoryRouter>);
  fireEvent.change(screen.getByTestId("login-email"), { target: { value: "a@example.com" } });
  fireEvent.change(screen.getByTestId("login-password"), { target: { value: "wrong-password" } });
  fireEvent.click(screen.getByTestId("login-submit"));

  expect(await screen.findByRole("alert")).toHaveTextContent("사유: 도배");
  expect(screen.getByRole("link", { name: "운영 원칙" })).toHaveAttribute("href", "/rules");
  expect(screen.getByRole("link", { name: "문의하기" })).toHaveAttribute("href", "/contact");
});

it("sends the address of a guest with the inquiry", async () => {
  const bodies: unknown[] = [];
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
    if (String(input).endsWith("/members/me")) return Promise.resolve(new Response("{}", { status: 401 }));
    if (init?.method === "POST") bodies.push(JSON.parse(String(init.body)));
    return json(String(input).endsWith("/csrf") ? { token: "csrf" } : { id: "one" });
  }));
  render(<MemoryRouter><AuthProvider><ContactPage /></AuthProvider></MemoryRouter>);
  const address = await screen.findByLabelText("답변 받을 이메일 (선택)");
  fireEvent.change(screen.getByLabelText("제목"), { target: { value: "질문" } });
  fireEvent.change(screen.getByLabelText("내용"), { target: { value: "내용" } });
  fireEvent.change(address, { target: { value: " guest@example.com " } });
  fireEvent.click(screen.getByRole("button", { name: "보내기" }));

  expect(await screen.findByText(/적어 주신 이메일로/)).toBeInTheDocument();
  expect(bodies).toEqual([{ kind: "INQUIRY", title: "질문", body: "내용", replyEmail: "guest@example.com" }]);
});
