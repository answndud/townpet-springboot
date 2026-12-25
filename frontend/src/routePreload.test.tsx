import { fireEvent, render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import * as routePreload from "./routePreload";

vi.mock("./BestPage", () => { throw new Error("offline"); });

afterEach(() => {
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe("matchPreloadPath", () => {
  it.each([
    ["/boards/all", "/boards"],
    ["/boards/care?q=cat", "/boards"],
    ["/boards/marketplace", "/boards/marketplace"],
    ["/boards/marketplace/?q=bag#top", "/boards/marketplace"],
    ["/animals/dog", "/animals"],
    ["/marketplace", "/marketplace"],
    ["/boardsmith", null],
    ["/boards-old/all", null],
    ["/guides", null],
    ["/", null],
  ])("matches %s by path segment", (href, expected) => {
    expect(routePreload.matchPreloadPath(href)).toBe(expected);
  });
});

it("swallows a failed preload", async () => {
  const unhandled = vi.fn();
  process.on("unhandledRejection", unhandled);
  try {
    routePreload.preloadRoute("/best");
    await expect(import("./BestPage")).rejects.toThrow();
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(unhandled).not.toHaveBeenCalled();
  } finally {
    process.off("unhandledRejection", unhandled);
  }
});

it("preloads a board on hover and on focus only", () => {
  vi.stubGlobal("fetch", vi.fn(() => Promise.resolve(new Response("{}", { status: 401 }))));
  const preload = vi.spyOn(routePreload, "preloadRoute").mockImplementation(() => undefined);
  render(<MemoryRouter><App /></MemoryRouter>);
  const link = within(screen.getByRole("navigation", { name: "게시판" })).getByRole("link", { name: "강아지" });
  expect(preload).not.toHaveBeenCalled();

  fireEvent.mouseEnter(link);
  expect(preload.mock.calls).toEqual([["/animals/dog"]]);
  fireEvent.focus(link);
  expect(preload.mock.calls).toEqual([["/animals/dog"], ["/animals/dog"]]);
});
