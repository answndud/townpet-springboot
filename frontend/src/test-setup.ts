import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterEach, beforeEach } from "vitest";

afterEach(cleanup);

// Page positions are remembered for the tab; every test starts in a new one.
beforeEach(() => sessionStorage.clear());
