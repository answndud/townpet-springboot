import { type ClipboardEvent, type KeyboardEvent, type MouseEvent, type ReactNode, useEffect, useRef, useState } from "react";
import { COLORS, SIZES, type StyledBody, colorOf, linesOf, lookAround, readBody, sizeOf } from "../utils/bodyStyles";

const TEXT_COLOR = "#202b36";
const TEXT_SIZE = "3";
const NO_LOOK = { bold: false, italic: false, underline: false, strikeThrough: false, color: "", size: "" };
const MARKS = [["bold", "굵게", <b>가</b>], ["italic", "기울임", <i>가</i>], ["underline", "밑줄", <u>가</u>], ["strikeThrough", "취소선", <s>가</s>]] as const;

/** What was last copied here. The same text keeps its looks when it is pasted; text from elsewhere comes in plain. */
let copied: { text: string; styled: StyledBody } | null = null;

const lines = (text: string) => text.replace(/\r\n?/g, "\n");
/** A press on the tools must not take the selection out of the text. */
const keepSelection = (event: MouseEvent) => event.preventDefault();

/**
 * A text with bold, color and size. The browser edits it, so that Korean input, undo and the phone keyboard work as
 * everywhere else; what it makes is read back as plain text and looks.
 */
export default function BodyEditor({ label, body, styles, maxLength, placeholder, onChange }: StyledBody & { label: string; maxLength: number; placeholder?: string; onChange: (value: StyledBody) => void }) {
  const field = useRef<HTMLDivElement>(null);
  const shown = useRef<string | null>(null);
  const [look, setLook] = useState(NO_LOOK);
  const [menu, setMenu] = useState<"size" | "color" | null>(null);
  const tools = useRef<HTMLDivElement>(null);

  // Only a text from outside, such as a draft, is written into the field: writing while someone types would move the cursor.
  const value = JSON.stringify([body, styles]);
  useEffect(() => {
    if (shown.current === value || !field.current) return;
    shown.current = value;
    field.current.replaceChildren(...(body ? linesOf({ body, styles }) : []));
  }, [body, styles, value]);

  useEffect(() => {
    function follow() {
      const selection = document.getSelection();
      if (!selection?.anchorNode || !field.current?.contains(selection.anchorNode) || !document.queryCommandState) return;
      const on = (name: string) => document.queryCommandState(name);
      setLook({ bold: on("bold"), italic: on("italic"), underline: on("underline"), strikeThrough: on("strikeThrough"), color: colorOf(document.queryCommandValue("foreColor")) ?? "", size: sizeOf(document.queryCommandValue("fontSize")) ?? "" });
    }
    document.addEventListener("selectionchange", follow);
    return () => document.removeEventListener("selectionchange", follow);
  }, []);

  useEffect(() => {
    if (!menu) return;
    const close = (event: Event) => { if (!tools.current?.contains(event.target as Node)) setMenu(null); };
    document.addEventListener("pointerdown", close);
    return () => document.removeEventListener("pointerdown", close);
  }, [menu]);

  function changed() {
    if (!field.current) return;
    const next = readBody(field.current);
    shown.current = JSON.stringify([next.body, next.styles]);
    onChange(next);
  }

  function run(command: string, argument?: string) {
    setMenu(null);
    field.current?.focus();
    document.execCommand?.("styleWithCSS", false, "false");
    document.execCommand?.(command, false, argument);
    changed();
    document.dispatchEvent(new Event("selectionchange"));
  }

  function copy() {
    const selection = document.getSelection();
    if (!selection?.rangeCount || !field.current) return;
    const range = selection.getRangeAt(0);
    copied = { text: lines(selection.toString()), styled: readBody(range.cloneContents(), lookAround(range.commonAncestorContainer, field.current)) };
  }

  function paste(event: ClipboardEvent) {
    event.preventDefault();
    const text = lines(event.clipboardData.getData("text/plain"));
    if (!text) return;
    if (copied?.text === text) {
      const html = linesOf(copied.styled).map((line) => line.innerHTML.replace(/^<br>$/, "")).join("<br>");
      document.execCommand?.("insertHTML", false, html);
    } else document.execCommand?.("insertText", false, text);
    changed();
  }

  function shortcut(event: KeyboardEvent) {
    if (event.key === "Escape") setMenu(null);
  }

  const option = (name: string, current: boolean, command: string, argument: string, content: ReactNode) =>
    <button key={argument} type="button" aria-label={name} title={name} aria-pressed={current} onMouseDown={keepSelection} onClick={() => run(command, argument)}>{content}</button>;
  const over = body.length > maxLength;

  return (
    <div className="body-editor" onKeyDown={shortcut}>
      <div className="editor-tools" role="toolbar" aria-label="글 서식" ref={tools}>
        <span className="editor-menu">
          <button className="editor-menu-button" type="button" aria-label="글자 크기" aria-expanded={menu === "size"} onMouseDown={keepSelection} onClick={() => setMenu(menu === "size" ? null : "size")}>{SIZES.find(([code]) => code === look.size)?.[1] ?? "보통"}</button>
          {menu === "size" ? <span className="editor-options editor-sizes">{[...SIZES.slice(0, 1), ["", "보통", TEXT_SIZE] as const, ...SIZES.slice(1)].map(([code, name, size]) => option(name, look.size === code, "fontSize", size, <span className={code ? `text-${code.toLowerCase()}` : undefined}>{name}</span>))}</span> : null}
        </span>
        {MARKS.map(([command, name, sample]) => <button key={command} type="button" aria-label={name} title={name} aria-pressed={look[command]} onMouseDown={keepSelection} onClick={() => run(command)}>{sample}</button>)}
        <span className="editor-menu">
          <button type="button" aria-label="글자 색" title="글자 색" aria-expanded={menu === "color"} onMouseDown={keepSelection} onClick={() => setMenu(menu === "color" ? null : "color")}><span className={`editor-color ${look.color ? `text-${look.color.toLowerCase()}` : ""}`}>가</span></button>
          {menu === "color" ? <span className="editor-options editor-colors">{[["", "기본 색", TEXT_COLOR] as const, ...COLORS].map(([code, name, hex]) => option(name, look.color === code, "foreColor", hex, <span className="editor-swatch" style={{ background: hex }} />))}</span> : null}
        </span>
        <button className="editor-clear" type="button" aria-label="서식 지우기" title="서식 지우기" onMouseDown={keepSelection} onClick={() => run("removeFormat")}>
          <svg aria-hidden="true" width="20" height="20" viewBox="0 0 20 20" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round"><path d="M8 16.5 3.6 12a1.5 1.5 0 0 1 0-2.1l6.3-6.3a1.5 1.5 0 0 1 2.1 0l4.4 4.4a1.5 1.5 0 0 1 0 2.1L10 16.5H8ZM6.8 6.8l6.4 6.4M10 16.5h7" /></svg>
        </button>
      </div>
      <div ref={field} className={body ? "editor-text post-body" : "editor-text post-body empty"} role="textbox" aria-multiline="true" aria-required="true" aria-label={label} data-placeholder={placeholder} contentEditable suppressContentEditableWarning
        onInput={changed} onCopy={copy} onCut={copy} onPaste={paste} onDrop={(event) => event.preventDefault()} />
      <p className={over ? "editor-count over" : "editor-count"}>{body.length.toLocaleString()}/{maxLength.toLocaleString()}</p>
    </div>
  );
}
