import { render, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { PublicationAttachments } from "./features/publication/components/PublicationAttachments";

afterEach(() => vi.unstubAllGlobals());

it("shows image attachments inline and PDF attachments as links", async () => {
  vi.stubGlobal("fetch", vi.fn<typeof fetch>(() => Promise.resolve(new Response(JSON.stringify([
    { id: "a", contentType: "image/jpeg", byteSize: 2048, url: "https://media.test/a" },
    { id: "b", contentType: "application/pdf", byteSize: 2048, url: "https://media.test/b" },
  ]), { headers: { "content-type": "application/json" } }))));

  render(<PublicationAttachments publicationId="post" />);

  expect(await screen.findByRole("img", { name: "첨부 이미지 1" })).toHaveAttribute("src", "https://media.test/a");
  const pdf = screen.getByRole("link", { name: "첨부 PDF 2 (2KB)" });
  expect(pdf).toHaveAttribute("href", "https://media.test/b");
  expect(pdf).toHaveAttribute("rel", "noreferrer");
});
