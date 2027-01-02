import { act, render } from "@testing-library/react";
import { MemoryRouter, type NavigateFunction, useNavigate } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import { useKeptScroll } from "./hooks/useKeptScroll";

let navigate: NavigateFunction;

function Page() {
  navigate = useNavigate();
  useKeptScroll();
  return null;
}

describe("useKeptScroll", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("opens a page at its top and returns to where the reader was, also when the list grows late", () => {
    let grow = () => {};
    vi.stubGlobal("ResizeObserver", class { constructor(changed: () => void) { grow = changed; } observe() {} disconnect() {} });
    const scrollTo = vi.fn();
    vi.stubGlobal("scrollTo", scrollTo);
    render(<MemoryRouter><Page /></MemoryRouter>);

    vi.stubGlobal("scrollY", 900);
    window.dispatchEvent(new Event("scroll"));
    act(() => { void navigate("/posts/1"); });
    expect(scrollTo).toHaveBeenLastCalledWith(0, 0);

    vi.stubGlobal("scrollY", 0);
    window.dispatchEvent(new Event("scroll"));
    act(() => { void navigate(-1); });
    expect(scrollTo).toHaveBeenLastCalledWith(0, 900);
    grow();
    expect(scrollTo).toHaveBeenCalledTimes(3);
  });
});
