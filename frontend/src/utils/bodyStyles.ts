import type { BodyStyle } from "../api/client";

export type Look = Omit<BodyStyle, "start" | "end">;
export type StyledBody = { body: string; styles: BodyStyle[] };

/** The color of the editor's own text. The server knows the names, and the style sheet shows a saved post in the same colors. */
export const COLORS = [["RED", "빨강", "#c0362c"], ["ORANGE", "주황", "#a85a00"], ["GREEN", "초록", "#23774a"], ["BLUE", "파랑", "#1674b1"], ["PURPLE", "보라", "#7a3fa8"], ["GRAY", "회색", "#66757f"]] as const;
/** The numbers are those of the browser's own font size command, where 3 is ordinary text. */
export const SIZES = [["SMALL", "작게", "2"], ["LARGE", "크게", "5"], ["XLARGE", "아주 크게", "6"]] as const;
export const MAX_STYLES = 1000;

const FLAGS = ["bold", "italic", "underline", "strike"] as const;
const TAGS: Record<string, typeof FLAGS[number]> = { B: "bold", STRONG: "bold", I: "italic", EM: "italic", U: "underline", S: "strike", STRIKE: "strike", DEL: "strike" };
const BLOCKS = new Set(["DIV", "P"]);

const rgb = (hex: string) => `rgb(${[1, 3, 5].map((at) => parseInt(hex.slice(at, at + 2), 16)).join(", ")})`;

export function colorOf(value: string) {
  return COLORS.find(([, , hex]) => value === hex || value === rgb(hex))?.[0];
}

export function sizeOf(value: string) {
  return value === "1" ? "SMALL" : value === "7" ? "XLARGE" : SIZES.find(([, , size]) => size === value)?.[0];
}

/** What one element of the editor adds to the look around it. */
function lookOf(element: HTMLElement, around: Look): Look {
  const look = { ...around };
  const flag = TAGS[element.tagName];
  if (flag) look[flag] = true;
  const { fontWeight, fontStyle, textDecorationLine, textDecoration, color } = element.style;
  if (fontWeight) look.bold = fontWeight === "bold" || Number(fontWeight) >= 600;
  if (fontStyle) look.italic = fontStyle === "italic";
  const line = textDecorationLine || textDecoration;
  if (line?.includes("underline")) look.underline = true;
  if (line?.includes("line-through")) look.strike = true;
  const ownColor = element.getAttribute("color")?.toLowerCase() || color;
  if (ownColor) look.color = colorOf(ownColor);
  const size = element.getAttribute("size");
  if (size) look.size = sizeOf(size);
  return look;
}

/** The look a part of the editor has from the elements around it. */
export function lookAround(node: Node, root: HTMLElement): Look {
  if (node === root || !node.parentNode) return {};
  const around = lookAround(node.parentNode, root);
  return node instanceof HTMLElement ? lookOf(node, around) : around;
}

const key = (look: Look) => [...FLAGS.map((flag) => look[flag] ? 1 : 0), look.color ?? "", look.size ?? ""].join();
const PLAIN = key({});

/** The last break of a line only holds the line open; any other one starts a new line. */
function breaksLine(node: Node, root: Node): boolean {
  for (let at: Node | null = node; at && at !== root && !(at !== node && BLOCKS.has(at.nodeName)); at = at.parentNode) if (at.nextSibling) return true;
  return false;
}

/** Reads the editor as plain text with the looks of its parts. Anything else in it is dropped. */
export function readBody(root: Node, around: Look = {}): StyledBody {
  let body = "";
  const styles: BodyStyle[] = [];
  let started = false; // something is on the page
  let fresh = false; // a block was opened and is still empty
  let ended = false; // a block was closed, so what follows is on a new line

  function add(text: string, look: Look) {
    const start = body.length;
    body += text;
    const last = styles.at(-1);
    if (key(look) === PLAIN) return;
    if (last && last.end === start && key(last) === key(look)) last.end = body.length;
    else styles.push({ start, end: body.length, ...Object.fromEntries(Object.entries(look).filter(([, value]) => value)) });
  }
  function inline() {
    if (ended) body += "\n";
    started = true; fresh = false; ended = false;
  }
  function walk(node: Node, look: Look) {
    if (node.nodeType === Node.TEXT_NODE) {
      const text = (node.nodeValue ?? "").replace(/\u00a0/g, " ").replace(/[\u200b\ufeff]/g, "");
      if (!text) return;
      inline();
      add(text, look);
    } else if (node instanceof HTMLElement) {
      if (node.tagName === "BR") {
        inline();
        if (breaksLine(node, root)) body += "\n";
        return;
      }
      if (["SCRIPT", "STYLE"].includes(node.tagName)) return;
      const block = BLOCKS.has(node.tagName);
      if (block) {
        if (started && !fresh) body += "\n";
        started = true; fresh = true; ended = false;
      }
      const own = lookOf(node, look);
      node.childNodes.forEach((child) => walk(child, own));
      if (block) { ended = true; fresh = false; }
    }
  }
  root.childNodes.forEach((child) => walk(child, around));
  return { body, styles };
}

/** The text cut where its look changes. */
export function partsOf(body: string, styles: BodyStyle[] = []) {
  const parts: Array<{ text: string; look: Look }> = [];
  let at = 0;
  for (const { start, end, ...look } of styles) {
    if (start < at || end > body.length) continue;
    if (start > at) parts.push({ text: body.slice(at, start), look: {} });
    parts.push({ text: body.slice(start, end), look });
    at = end;
  }
  if (at < body.length) parts.push({ text: body.slice(at), look: {} });
  return parts;
}

function element(look: Look, text: string): Node {
  let node: Node = document.createTextNode(text);
  const wrap = (tag: string, attributes: Record<string, string> = {}) => {
    const outer = document.createElement(tag);
    for (const [name, value] of Object.entries(attributes)) outer.setAttribute(name, value);
    outer.append(node);
    node = outer;
  };
  if (look.bold) wrap("b");
  if (look.italic) wrap("i");
  if (look.underline) wrap("u");
  if (look.strike) wrap("strike");
  const color = COLORS.find(([code]) => code === look.color)?.[2];
  const size = SIZES.find(([code]) => code === look.size)?.[2];
  if (color || size) wrap("font", { ...(color ? { color } : {}), ...(size ? { size } : {}) });
  return node;
}

/** One block for each line, the way browsers build a line that is typed. */
export function linesOf({ body, styles }: StyledBody): HTMLElement[] {
  const lines = [document.createElement("div")];
  for (const { text, look } of partsOf(body, styles)) {
    text.split("\n").forEach((piece, index) => {
      if (index) lines.push(document.createElement("div"));
      if (piece) lines.at(-1)!.append(element(look, piece));
    });
  }
  for (const line of lines) if (!line.hasChildNodes()) line.append(document.createElement("br"));
  return lines;
}
