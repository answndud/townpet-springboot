import { Fragment } from "react";
import type { BodyStyle } from "../api/client";
import { partsOf } from "../utils/bodyStyles";

/** The body of a post with the looks its writer chose. */
export default function StyledText({ body, styles }: { body: string; styles?: BodyStyle[] }) {
  return partsOf(body, styles).map(({ text, look }, index) => {
    let part = <>{text}</>;
    if (look.bold) part = <strong>{part}</strong>;
    if (look.italic) part = <em>{part}</em>;
    if (look.underline) part = <u>{part}</u>;
    if (look.strike) part = <s>{part}</s>;
    const names = [look.color && `text-${look.color.toLowerCase()}`, look.size && `text-${look.size.toLowerCase()}`].filter(Boolean).join(" ");
    return names ? <span className={names} key={index}>{part}</span> : <Fragment key={index}>{part}</Fragment>;
  });
}
