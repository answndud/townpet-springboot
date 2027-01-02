import { fireEvent, screen } from "@testing-library/react";

/** Writes into the post editor, which is not a form control, the way a browser would leave it. */
export function writeBody(text: string) {
  const editor = screen.getByLabelText("본문");
  editor.textContent = text;
  fireEvent.input(editor);
}
