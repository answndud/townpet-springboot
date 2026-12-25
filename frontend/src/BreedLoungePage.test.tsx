import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "./auth/AuthContext";
import BreedLoungePage from "./BreedLoungePage";

function item(id: string, title: string, href: string | null) {
  return { id, title, href, createdAt: "2026-08-10T10:00:00Z" };
}

afterEach(() => vi.unstubAllGlobals());

describe("breed lounge", () => {
  it("links each item to its own page and falls back to the post page", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>(async (input) => {
      const path = String(input);
      const body = path.startsWith("/api/v1/catalog/breeds/")
        ? { code: "golden-retriever", species: "DOG", name: "골든 리트리버", description: "" }
        : path.startsWith("/api/lounges/")
          ? { items: [item("a", "분양 글", "/marketplace/a"), item("b", "일반 글", null)], page: { nextCursor: null, hasNext: false } }
          : null;
      return new Response(JSON.stringify(body ?? {}), { status: body ? 200 : 401, headers: { "content-type": "application/json" } });
    }));
    render(
      <MemoryRouter initialEntries={["/lounges/breeds/golden-retriever"]}>
        <AuthProvider>
          <Routes><Route path="/lounges/breeds/:breedCode" element={<BreedLoungePage />} /></Routes>
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(await screen.findByRole("link", { name: "분양 글" })).toHaveAttribute("href", "/marketplace/a");
    expect(screen.getByRole("link", { name: "일반 글" })).toHaveAttribute("href", "/posts/b");
  });
});
