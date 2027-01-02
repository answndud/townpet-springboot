const DATE_TIME_FORMATTER = new Intl.DateTimeFormat("ko-KR", {
  year: "numeric",
  month: "numeric",
  day: "numeric",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});
const DATE_TIME_LONG_FORMATTER = new Intl.DateTimeFormat("ko-KR", {
  year: "numeric",
  month: "long",
  day: "numeric",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});
const DATE_ONLY_FORMATTER = new Intl.DateTimeFormat("ko-KR", {
  year: "numeric",
  month: "numeric",
  day: "numeric",
});
const DATE_MEDIUM_TIME_FORMATTER = new Intl.DateTimeFormat("ko-KR", {
  year: "numeric",
  month: "numeric",
  day: "numeric",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});
const DATE_COMPACT_FORMATTER = new Intl.DateTimeFormat("ko-KR", {
  month: "short",
  day: "numeric",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});
const DATE_COMPACT_WITH_YEAR_FORMATTER = new Intl.DateTimeFormat("ko-KR", {
  year: "numeric",
  month: "short",
  day: "numeric",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});

/** Local wall-clock value for a `datetime-local` input. */
export function toDateTimeLocalValue(date: Date) {
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}

export function formatDateTime(value: string) {
  return DATE_TIME_FORMATTER.format(new Date(value));
}

export function formatDateTimeLong(value: string) {
  return DATE_TIME_LONG_FORMATTER.format(new Date(value));
}

export function formatDateOnly(value: string) {
  return DATE_ONLY_FORMATTER.format(new Date(value));
}

export function formatDateMediumTime(value: string) {
  return DATE_MEDIUM_TIME_FORMATTER.format(new Date(value));
}

export function formatDateCompactTime(value: string, now = new Date()) {
  const date = new Date(value);
  return (date.getFullYear() === now.getFullYear()
    ? DATE_COMPACT_FORMATTER
    : DATE_COMPACT_WITH_YEAR_FORMATTER
  ).format(date);
}

/** Short time for a dense list: the hour for today, otherwise the date. */
export function formatListTime(value: string, now = new Date()) {
  const date = new Date(value);
  const two = (number: number) => String(number).padStart(2, "0");
  if (date.toDateString() === now.toDateString()) return `${two(date.getHours())}:${two(date.getMinutes())}`;
  const day = `${two(date.getMonth() + 1)}.${two(date.getDate())}`;
  return date.getFullYear() === now.getFullYear() ? day : `${two(date.getFullYear() % 100)}.${day}`;
}

/** Date and hour of a comment, without the year while it is this one. */
export function formatCommentTime(value: string, now = new Date()) {
  const date = new Date(value);
  const two = (number: number) => String(number).padStart(2, "0");
  const day = `${two(date.getMonth() + 1)}.${two(date.getDate())}`;
  const year = date.getFullYear() === now.getFullYear() ? "" : `${two(date.getFullYear() % 100)}.`;
  return `${year}${day} ${two(date.getHours())}:${two(date.getMinutes())}`;
}

export function formatMonthDay(value: string) {
  const date = new Date(value);
  return `${date.getMonth() + 1}월 ${date.getDate()}일`;
}
