import "@testing-library/jest-dom/vitest";
import { cleanup, configure } from "@testing-library/react";
import { afterEach, beforeEach } from "vitest";

afterEach(cleanup);

// The default second is too short for the first lazy page on a busy machine. A passing test never waits this long.
configure({ asyncUtilTimeout: 4000 });

// Page positions are remembered for the tab; every test starts in a new one.
beforeEach(() => sessionStorage.clear());
