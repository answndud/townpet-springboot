import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";
import PhotoField, { usePhotos } from "./components/PhotoField";
import { PublicationAttachments } from "./features/publication/components/PublicationAttachments";

afterEach(() => vi.unstubAllGlobals());

it("shows image attachments inline and PDF attachments as links", async () => {
  vi.stubGlobal("fetch", vi.fn<typeof fetch>(() => Promise.resolve(new Response(JSON.stringify([
    { id: "a", contentType: "image/jpeg", byteSize: 2048, url: "https://media.test/a" },
    { id: "b", contentType: "application/pdf", byteSize: 2048, url: "https://media.test/b" },
  ]), { headers: { "content-type": "application/json" } }))));

  render(<PublicationAttachments id="post" />);

  expect(await screen.findByRole("img", { name: "첨부 이미지 1" })).toHaveAttribute("src", "https://media.test/a");
  const pdf = screen.getByRole("link", { name: "첨부 PDF 2 (2KB)" });
  expect(pdf).toHaveAttribute("href", "https://media.test/b");
  expect(pdf).toHaveAttribute("rel", "noreferrer");

  // jsdom has no modal dialogs.
  HTMLDialogElement.prototype.showModal = function () { this.open = true; };
  HTMLDialogElement.prototype.close = function () { this.open = false; this.dispatchEvent(new Event("close")); };
  fireEvent.click(screen.getByRole("button", { name: "첨부 이미지 1 크게 보기" }));
  expect(screen.getByRole("dialog", { name: "첨부 이미지 1" })).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "닫기" }));
  await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
});

function Form() {
  const photos = usePhotos();
  return <PhotoField photos={photos} />;
}

it("says which file cannot be used and why before anything is saved", async () => {
  render(<MemoryRouter><Form /></MemoryRouter>);
  const file = (name: string, type: string, size = 10) => {
    const made = new File(["x"], name, { type });
    Object.defineProperty(made, "size", { value: size });
    return made;
  };
  URL.createObjectURL = vi.fn(() => "blob:photo");
  URL.revokeObjectURL = vi.fn();
  // A phone photo is over the limit only until it is shrunk.
  vi.stubGlobal("createImageBitmap", vi.fn(() => Promise.resolve({ width: 4000, height: 3000, close() {} })));
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({ drawImage() {} } as never);
  vi.spyOn(HTMLCanvasElement.prototype, "toBlob").mockImplementation((done, type) => done(new Blob(["small"], { type })));

  fireEvent.change(screen.getByLabelText(/사진 \(선택\)/), { target: { files: [
    file("산책.heic", "image/heic"), file("움짤.gif", "image/gif", 11 * 1024 * 1024), file("폰사진.jpg", "image/jpeg", 12 * 1024 * 1024),
  ] } });

  expect(await screen.findByText(/‘움짤.gif’은\(는\) 10MB를 넘어/)).toBeInTheDocument();
  expect(screen.getByText(/‘산책.heic’은\(는\) 올릴 수 없는 형식/)).toBeInTheDocument();
  expect(screen.getAllByRole("button", { name: /빼기/ }).map((button) => button.getAttribute("aria-label"))).toEqual(["폰사진.jpg 빼기"]);
  vi.restoreAllMocks();
});
