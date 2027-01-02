import { fireEvent, render, screen } from "@testing-library/react";
import { readFileSync } from "node:fs";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";

function response(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json" },
  });
}

function publication(id: string, title: string) {
  return {
    id,
    kind: "PUBLICATION",
    type: "FREE_BOARD",
    title,
    body: `${title} 본문입니다.`,
    authorId: "00000000-0000-4000-8000-000000000201",
    neighborhoodId: null,
    status: "ACTIVE",
    lifecycle: "ACTIVE",
    createdAt: "2026-08-10T09:00:00Z",
    updatedAt: "2026-08-10T09:00:00Z",
    version: 0,
    href: `/posts/${id}`,
  };
}

afterEach(() => {
  window.localStorage.clear();
  vi.unstubAllGlobals();
});

describe("Publication feed journeys", () => {
  it("asks for exactly the lists that nginx has the browser load early", async () => {
    const early = [...readFileSync("../deploy/nginx.conf.template", "utf8").matchAll(/<(\/api\/[^>]+)>; rel=preload/g)].map(([, path]) => path);
    const fetchMock = vi.fn<typeof fetch>(() => Promise.resolve(response({ items: [] })));
    vi.stubGlobal("fetch", fetchMock);
    render(<MemoryRouter initialEntries={["/"]}><App /></MemoryRouter>);
    await screen.findByRole("heading", { name: "최신글" });
    const asked = fetchMock.mock.calls.map(([input]) => String(input)).filter((path) => path.startsWith("/api/v1/discovery"));
    expect(early).toHaveLength(2);
    expect(asked.sort()).toEqual(early.sort());
  });

  it("opens the newest posts by themselves, keeping the chosen kind and the page", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => Promise.resolve(response(String(input).includes("/discovery?")
      ? { items: [publication("0198f342-13d7-7000-8000-000000000001", "새 글")], page: { nextCursor: "next", hasNext: true } } : { items: [] }))));
    render(<MemoryRouter initialEntries={["/"]}><App /></MemoryRouter>);
    await screen.findByRole("heading", { level: 1, name: "메인" });
    fireEvent.click(screen.getByRole("button", { name: "질문" }));
    const more = screen.getAllByRole("link", { name: "더보기" }).map((link) => link.getAttribute("href"));
    expect(more).toContain("/?view=latest&type=QA_QUESTION");
    fireEvent.click(await screen.findByRole("button", { name: "다음 페이지" }));
    expect(await screen.findByRole("heading", { level: 1, name: "최신글" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "인기글" })).not.toBeInTheDocument();
    fireEvent.click(await screen.findByRole("button", { name: "이전 페이지" }));
    expect(screen.getByRole("heading", { level: 1, name: "최신글" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "질문" })).toHaveAttribute("aria-pressed", "true");
  });

  it("loads the public feed and appends the stable-cursor page", async () => {
    const firstId = "0198f342-13d7-7000-8000-000000000001";
    const secondId = "0198f342-13d7-7000-8000-000000000002";
    const fetchMock = vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ detail: "Unauthorized" }, 401));
      if (/\/(gatherings|listings|alerts)\?/.test(path)) return Promise.resolve(response({ items: [] }));
      if (path.includes("/popular")) return Promise.resolve(response({ items: [], page: { nextCursor: null, hasNext: false } }));
      if (path.includes("cursor=next-page")) {
        return Promise.resolve(
          response({
            items: [publication(secondId, "두 번째 전체 글")],
            page: { nextCursor: null, hasNext: false },
          }),
        );
      }
      return Promise.resolve(
        response({
          items: [publication(firstId, "첫 번째 전체 글")],
          page: { nextCursor: "next-page", hasNext: true },
        }),
      );
    });
    vi.stubGlobal("fetch", fetchMock);

    render(
      <MemoryRouter initialEntries={["/"]}>
        <App />
      </MemoryRouter>,
    );

    expect(await screen.findByRole("link", { name: "첫 번째 전체 글" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "다음 페이지" }));
    expect(await screen.findByRole("link", { name: "두 번째 전체 글" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "첫 번째 전체 글" })).not.toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      "/api/v1/discovery?limit=20&cursor=next-page&type=FREE_BOARD%2CQA_QUESTION%2CPET_SHOWCASE%2CHOSPITAL_REVIEW%2CFOOD_REVIEW%2CPRODUCT_REVIEW%2CPLACE_REVIEW%2CGROOMING_REVIEW",
      expect.objectContaining({ credentials: "include" }),
    );
  });

  it("resolves a direct page URL through the cursor chain", async () => {
    const fetchMock = vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ detail: "Unauthorized" }, 401));
      if (/\/(gatherings|listings|alerts)\?/.test(path)) return Promise.resolve(response({ items: [] }));
      if (path.includes("cursor=page-two")) {
        return Promise.resolve(response({ items: [publication("0198f342-13d7-7000-8000-000000000012", "두 번째 페이지")], page: { nextCursor: null, hasNext: false } }));
      }
      return Promise.resolve(response({ items: [publication("0198f342-13d7-7000-8000-000000000011", "첫 번째 페이지")], page: { nextCursor: "page-two", hasNext: true } }));
    });
    vi.stubGlobal("fetch", fetchMock);

    render(<MemoryRouter initialEntries={["/?page=2"]}><App /></MemoryRouter>);

    expect(await screen.findByRole("link", { name: "두 번째 페이지" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "첫 번째 페이지" })).not.toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      "/api/v1/discovery?limit=20&cursor=page-two&type=FREE_BOARD%2CQA_QUESTION%2CPET_SHOWCASE%2CHOSPITAL_REVIEW%2CFOOD_REVIEW%2CPRODUCT_REVIEW%2CPLACE_REVIEW%2CGROOMING_REVIEW",
      expect.objectContaining({ credentials: "include" }),
    );
  });

});
