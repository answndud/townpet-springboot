import { expect, it } from "vitest";
import { linesOf, partsOf, readBody } from "./bodyStyles";

function read(html: string) {
  const root = document.createElement("div");
  root.innerHTML = html;
  return readBody(root);
}

it("reads the lines the way the browsers build them", () => {
  expect(read("첫 줄<div>둘째 줄</div><div><br></div><div>넷째&nbsp;줄</div>").body).toBe("첫 줄\n둘째 줄\n\n넷째 줄");
  expect(read("<div>가<br>나<br></div>").body).toBe("가\n나");
  expect(read("<div><b>가<br></b>나</div>").body).toBe("가\n나");
  expect(read("<div><br></div>").body).toBe("");
});

it("reads looks from tags and from style, and drops everything else", () => {
  expect(read('<div><b>굵게</b><i><font color="#c0362c" size="5">빨강</font></i></div>').styles).toEqual([
    { start: 0, end: 2, bold: true }, { start: 2, end: 4, italic: true, color: "RED", size: "LARGE" },
  ]);
  expect(read('<div><span style="font-weight:700;color:rgb(22, 116, 177)">파랑</span></div>').styles).toEqual([{ start: 0, end: 2, bold: true, color: "BLUE" }]);
  expect(read('<div><a href="https://a.test"><font color="#123456">글</font></a><script>x</script></div>')).toEqual({ body: "글", styles: [] });
});

it("gives back what it was given", () => {
  const styled = { body: "제목\n\n본문 😀 끝\n", styles: [{ start: 0, end: 2, bold: true, size: "XLARGE" as const }, { start: 7, end: 9, underline: true, strike: true, color: "GREEN" as const }] };
  const root = document.createElement("div");
  root.append(...linesOf(styled));
  expect(readBody(root)).toEqual(styled);
  expect(partsOf(styled.body, styled.styles).map((part) => part.text).join("")).toBe(styled.body);
});

it("keeps one look over several lines", () => {
  const styled = { body: "가\n나", styles: [{ start: 0, end: 3, bold: true }] };
  const root = document.createElement("div");
  root.append(...linesOf(styled));
  expect(readBody(root).styles).toEqual([{ start: 0, end: 1, bold: true }, { start: 2, end: 3, bold: true }]);
});
