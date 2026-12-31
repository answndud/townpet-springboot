import { fireEvent, render, screen } from "@testing-library/react";
import { Link, MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { expect, it, vi } from "vitest";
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
