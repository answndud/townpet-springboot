import { Link } from "react-router-dom";
import type { LostAnimalKind, LostFoundAlert } from "../../api/client";
import { RowPhoto } from "../../components/PostRows";
import { formatListTime } from "../../utils/date";
import { ANIMAL_BOARD_OPTIONS } from "../member/AnimalBoardCatalog";

export const ANIMAL_KINDS = ANIMAL_BOARD_OPTIONS.map(({ code, label }) => [code as LostAnimalKind, label] as const);

/** Nothing for a post whose animal was never named. */
export function animalKindLabel(kind?: LostAnimalKind) {
  return ANIMAL_KINDS.find(([code]) => code === kind)?.[1];
}

export function alertState(alert: Pick<LostFoundAlert, "kind" | "status">) {
  if (alert.status === "RESOLVED") return "해결";
  if (alert.status === "CLOSED") return "종료";
  return alert.kind === "LOST" ? "찾는 중" : "보호 중";
}

export function AlertState({ alert }: { alert: Pick<LostFoundAlert, "kind" | "status"> }) {
  const searching = alert.status === "ACTIVE" && alert.kind === "LOST";
  return <strong className={searching ? "alert-state searching" : "alert-state"}>{alertState(alert)}</strong>;
}

export default function LostFoundRows({ alerts }: { alerts: LostFoundAlert[] }) {
  return (
    <ul className="lost-rows" aria-label="찾습니다 목록">
      {alerts.map((alert) => (
        <li key={alert.id}>
          <AlertState alert={alert} />
          <Link to={`/lost-found/${alert.id}`}>{alert.title}</Link>
          <RowPhoto src={alert.imageUrl} />
          <time dateTime={alert.lastSeenAt}>{formatListTime(alert.lastSeenAt)}</time>
        </li>
      ))}
    </ul>
  );
}
