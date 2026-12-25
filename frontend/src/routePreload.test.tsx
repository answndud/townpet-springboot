import { fireEvent, render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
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

describe("header menus", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", vi.fn(() => Promise.resolve(new Response("{}", { status: 401 }))));
  });

  it.each([
    ["동물 게시판", "강아지 게시판", "/animals/dog"],
    ["공통게시판", "이웃 돌봄", "/boards/care"],
  ])("preloads a %s link on hover and on focus only", (menuLabel, linkLabel, href) => {
    const preload = vi.spyOn(routePreload, "preloadRoute").mockImplementation(() => undefined);
    render(<MemoryRouter><App /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: menuLabel }));
    const menu = screen.getByRole("menu", { name: `${menuLabel} 바로가기` });
    const link = within(menu).getByRole("menuitem", { name: linkLabel });
    expect(preload).not.toHaveBeenCalled();

    fireEvent.mouseEnter(link);
    expect(preload.mock.calls).toEqual([[href]]);
    fireEvent.focus(link);
    expect(preload.mock.calls).toEqual([[href], [href]]);
  });
});
