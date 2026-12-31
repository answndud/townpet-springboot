/** Moves to the first required field that is empty, too short or not an address, and says what it needs. Null when nothing is missing. */
export function missingField(form: HTMLFormElement) {
  for (const field of form.querySelectorAll<HTMLInputElement | HTMLTextAreaElement>("input[required],textarea[required]")) {
    const filled = Boolean(field.type === "password" ? field.value : field.value.trim());
    const tooShort = field.value.length < field.minLength;
    if (filled && !tooShort && !field.validity.typeMismatch) continue;
    field.focus();
    if (filled && !tooShort) return "이메일 주소가 맞는지 확인해 주세요.";
    const name = (field.getAttribute("aria-label") ?? field.labels?.[0]?.firstChild?.textContent ?? "빈칸").trim();
    const particle = (name.charCodeAt(name.length - 1) - 0xac00) % 28 ? "을" : "를";
    return `${name}${particle} ${tooShort ? `${field.minLength}자 이상 ` : ""}입력해 주세요.`;
  }
  return null;
}
