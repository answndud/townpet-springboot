import { renderHook, waitFor } from "@testing-library/react";
import { beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "./api/client";
import { useCursorPagination } from "./hooks/useCursorPagination";

const fetchPage = vi.fn((cursor?: string) => {
  const page = cursor ? Number(cursor.slice(1)) : 1;
  return Promise.resolve({ items: [`item ${page}`], page: { nextCursor: `c${page + 1}`, hasNext: true } });
});

function open(page: number, queryKey = "latest") {
  return renderHook(() => useCursorPagination<string>({ page, pageSize: 1, queryKey, fetchPage }));
}

beforeEach(() => { sessionStorage.clear(); fetchPage.mockClear(); });

it("reopens a deep page of the same list with one request", async () => {
  const first = open(5);
  await waitFor(() => expect(first.result.current.items).toEqual(["item 5"]));
  expect(fetchPage).toHaveBeenCalledTimes(5);
  first.unmount();

  fetchPage.mockClear();
  const second = open(5);
  await waitFor(() => expect(second.result.current.items).toEqual(["item 5"]));
  expect(fetchPage).toHaveBeenCalledTimes(1);
  second.unmount();

  fetchPage.mockClear();
  const other = open(3, "popular");
  await waitFor(() => expect(other.result.current.items).toEqual(["item 3"]));
  expect(fetchPage).toHaveBeenCalledTimes(3);
});

it("walks from the start when the server rejects a remembered cursor", async () => {
  sessionStorage.setItem("townpet:cursors:latest", JSON.stringify([[3, "c3"]]));
  fetchPage.mockRejectedValueOnce(new ApiError(400, {}));

  const { result } = open(3);

  await waitFor(() => expect(result.current.items).toEqual(["item 3"]));
  expect(fetchPage.mock.calls.map(([cursor]) => cursor)).toEqual(["c3", undefined, "c2", "c3"]);
});
