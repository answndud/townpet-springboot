import { type InputHTMLAttributes, type MouseEvent, type TextareaHTMLAttributes, useId, useLayoutEffect, useRef, useState } from "react";

/** A few choices that are all in sight, in place of a list that has to be opened. */
/** An empty value starts with nothing chosen, and the form cannot be sent until something is. */
export function ChoiceField<T extends string>({ label, options, value, disabled, onChange }: { label: string; options: ReadonlyArray<readonly [T, string]>; value: T | ""; disabled?: boolean; onChange: (value: T) => void }) {
  const name = useId();
  return (
    <fieldset className="choice-field" disabled={disabled}>
      <legend>{label}</legend>
      <div className="choices">{options.map(([code, text]) => <label key={code}><input required type="radio" name={name} value={code} checked={value === code} onChange={() => onChange(code)} /><span>{text}</span></label>)}</div>
    </fieldset>
  );
}

/** A value of 0 has no star yet; the form cannot be sent like that. */
export function StarField({ label, value, onChange }: { label: string; value: number; onChange: (value: number) => void }) {
  const name = useId();
  return (
    <fieldset className="choice-field">
      <legend>{label}</legend>
      <div className="star-choices">
        <span>{[1, 2, 3, 4, 5].map((star) => <label className={star <= value ? "on" : undefined} key={star}><input required type="radio" name={name} value={star} aria-label={`${star}점`} checked={value === star} onChange={() => onChange(star)} /></label>)}</span>
        <output>{value ? `${value}점` : "별을 눌러 주세요"}</output>
      </div>
    </fieldset>
  );
}

/** Grows with its text from `rows` up, and shows how much was written in its corner. The number is drawn by the style sheet so that it is not read as part of the label. */
export function TextArea({ value, maxLength, rows = 3, ...rest }: TextareaHTMLAttributes<HTMLTextAreaElement> & { value: string }) {
  return <span className="text-area" data-count={maxLength && `${value.length.toLocaleString()}/${maxLength.toLocaleString()}`}><textarea {...rest} rows={rows} style={{ minHeight: `calc(${rows} * 1.65em + 44px)` }} maxLength={maxLength} value={value} /></span>;
}

/** An amount in won, with commas. `value` and `onChange` have the digits only. */
export function MoneyInput({ value, onChange }: { value: string; onChange: (digits: string) => void }) {
  const field = useRef<HTMLInputElement>(null);
  const after = useRef<number | null>(null);
  const shown = value && Number(value).toLocaleString("ko-KR");
  // The commas move while typing, so the cursor is put back before the digits that were after it.
  useLayoutEffect(() => {
    if (after.current === null || !field.current) return;
    let at = shown.length;
    for (let left = after.current; left > 0 && at > 0; at--) if (shown[at - 1] !== ",") left--;
    // Behind a comma the next backspace would only take the comma.
    if (shown[at - 1] === ",") at--;
    after.current = null;
    field.current.setSelectionRange(at, at);
  });
  return (
    <span className="unit-field money-field" data-unit="원"><input ref={field} inputMode="numeric" autoComplete="off" placeholder="0" value={shown} onChange={(event) => {
      const { value: typed, selectionStart } = event.target;
      after.current = typed.slice(selectionStart ?? typed.length).replace(/\D/g, "").length;
      onChange(typed.replace(/\D/g, "").replace(/^0+(?=\d)/, "").slice(0, 10));
    }} /></span>
  );
}

export function CountField({ label, unit, min, max, value, onChange }: { label: string; unit: string; min: number; max: number; value: string; onChange: (value: string) => void }) {
  const id = useId();
  const count = Number(value) || 0;
  const step = (by: number) => onChange(String(Math.min(max, Math.max(min, count + by))));
  return (
    <div className="count-field">
      <label htmlFor={id}>{label}</label>
      <div>
        <button type="button" aria-label={`한 ${unit} 줄이기`} disabled={count <= min} onClick={() => step(-1)}>−</button>
        <span className="unit-field" data-unit={unit}><input id={id} required type="number" inputMode="numeric" min={min} max={max} value={value} onChange={(event) => onChange(event.target.value)} /></span>
        <button type="button" aria-label={`한 ${unit} 늘리기`} disabled={count >= max} onClick={() => step(1)}>+</button>
      </div>
    </div>
  );
}

/** The whole field opens the calendar, not only its small icon. */
export function DateInput(props: InputHTMLAttributes<HTMLInputElement> & { type: "date" | "datetime-local" }) {
  function open(event: MouseEvent<HTMLInputElement>) {
    try { event.currentTarget.showPicker?.(); } catch { /* The field can still be typed in. */ }
  }
  return <input {...props} onClick={open} />;
}

/** A password that can be looked at before it is sent. */
export function PasswordInput({ label, ...rest }: Omit<InputHTMLAttributes<HTMLInputElement>, "type"> & { label: string }) {
  const [visible, setVisible] = useState(false);
  return (
    <div className="password-field">
      <label>{label}<input {...rest} type={visible ? "text" : "password"} spellCheck={false} autoCapitalize="none" /></label>
      <button type="button" aria-pressed={visible} onClick={() => setVisible(!visible)}>{visible ? "숨기기" : "표시"}</button>
    </div>
  );
}
