import { fireEvent, render, screen } from "@testing-library/react";
import { Link, MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { expect, it, vi } from "vitest";
import { clientErrorApi } from "../api/client";
import ErrorBoundary from "./ErrorBoundary";

function Broken(): never {
  throw new Error("broken page");
}

function Site() {
  const location = useLocation();
  return (
    <ErrorBoundary resetKey={location.key}>
      <Routes>
        <Route path="/" element={<p>홈 화면</p>} />
        <Route path="/broken" element={<Broken />} />
      </Routes>
      <Link to="/broken">다시</Link>
    </ErrorBoundary>
  );
}

it("shows the next page after a broken one", async () => {
  const log = vi.spyOn(console, "error").mockImplementation(() => undefined);
  render(<MemoryRouter initialEntries={["/broken"]}><Site /></MemoryRouter>);
  expect(screen.getByText("화면을 표시하는 중 문제가 발생했습니다")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("link", { name: "홈으로" }));
  expect(await screen.findByText("홈 화면")).toBeInTheDocument();
  log.mockRestore();
});

it("reports where a page broke but not what the error says", async () => {
  document.cookie = "XSRF-TOKEN=test";
  const sent = vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response(null, { status: 204 }));
  const error = new TypeError("내가 쓴 글");
  error.stack = "TypeError: 내가 쓴 글\n    at Post (https://townpet.cloud/assets/PostPage-a1b2.js:1:204)";
  clientErrorApi.report(error);
  await vi.waitFor(() => expect(sent).toHaveBeenCalled());
  const [path, init] = sent.mock.calls[0];
  expect(path).toContain("/api/v1/client-errors");
  expect(JSON.parse(String(init?.body))).toEqual({ name: "TypeError", route: "/", place: "PostPage-a1b2.js:1:204" });
  sent.mockRestore();
});
