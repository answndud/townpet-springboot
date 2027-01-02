import type { CSSProperties, ReactNode } from "react";
import { Link } from "react-router-dom";
import BoardSidebar from "./BoardSidebar";
import { RowPhoto } from "./PostRows";

export default function BoardPage({ children }: { children: ReactNode }) {
  return <main className="page board-layout"><div className="board-main">{children}</div><BoardSidebar /></main>;
}

export function BoardHeading({ title, note, children }: { title: ReactNode; note?: ReactNode; children?: ReactNode }) {
  return <div className="board-heading"><div><h1>{title}</h1>{note ? <p>{note}</p> : null}</div>{children}</div>;
}

export function ListTabs<T extends string>({ label, tabs, value, onChange, children }: { label: string; tabs: ReadonlyArray<readonly [T, ReactNode]>; value: T; onChange: (value: T) => void; children?: ReactNode }) {
  return (
    <div className="list-toolbar">
      <div role="group" aria-label={label}>
        {tabs.map(([code, text]) => <button key={code} type="button" aria-pressed={code === value} onClick={() => onChange(code)}>{text}</button>)}
      </div>
      {children}
    </div>
  );
}

/** Shows why a list is missing, or the list itself. */
export function ListState({ loading, loadingText = "목록을 불러오는 중...", error, onRetry, empty, children }: { loading: boolean; loadingText?: string; error?: string | null; onRetry?: () => void; empty?: ReactNode; children?: ReactNode }) {
  if (loading) return <p className="list-state" role="status">{loadingText}</p>;
  if (error) return <div className="list-state"><p role="alert">{error}</p>{onRetry ? <button className="button button-soft" type="button" onClick={onRetry}>다시 시도</button> : null}</div>;
  if (empty) return <p className="list-state">{empty}</p>;
  return <>{children}</>;
}

type Column = { label: string; width: string; number?: boolean };
export type DataRow = { key: string; href?: string; title: ReactNode; photo?: string | null; lead?: ReactNode; cells?: ReactNode[] };

/** The front page's row list for boards whose posts carry other facts, such as a price or a place. */
export function DataRows({ label, lead, title = "제목", columns = [], short = false, rows }: { /** The title and its one cell stay on one line on a phone. */ short?: boolean; label: string; lead?: Column; title?: string; columns?: Column[]; rows: DataRow[] }) {
  const template = [lead?.width, "minmax(0,1fr)", ...columns.map((column) => column.width)].filter(Boolean).join(" ");
  return (
    <div className={short ? "post-rows data-rows short-rows" : "post-rows data-rows"} style={{ "--row-columns": template } as CSSProperties}>
      <div className="post-row post-row-head" aria-hidden="true">
        {lead ? <span>{lead.label}</span> : null}<span>{title}</span>
        {columns.map((column) => <span className={column.number ? "number" : undefined} key={column.label}>{column.label}</span>)}
      </div>
      <ul aria-label={label}>
        {rows.map((row) => (
          <li className="post-row" key={row.key}>
            {lead ? <span className="post-row-board">{row.lead}</span> : null}
            <span className="post-row-title">{row.href ? <Link to={row.href}>{row.title}</Link> : <span>{row.title}</span>}<RowPhoto src={row.photo} /></span>
            {columns.map((column, index) => <span className={column.number ? "number" : "post-row-cell"} key={column.label}>{row.cells?.[index]}</span>)}
          </li>
        ))}
      </ul>
    </div>
  );
}

/** For lists whose items are read in place because they have no page of their own. */
export function Entry({ select, title, state, meta, children, actions, below }: { select?: ReactNode; title: ReactNode; state?: ReactNode; meta?: ReactNode; children?: ReactNode; actions?: ReactNode; below?: ReactNode }) {
  return (
    <li>
      <div className="entry-head">{select}<h2>{title}</h2>{state}</div>
      {meta ? <p className="entry-meta">{meta}</p> : null}
      {children ? <p className="entry-body">{children}</p> : null}
      {actions ? <div className="entry-actions">{actions}</div> : null}
      {below}
    </li>
  );
}

export function PostHeader({ board, title, meta }: { board: { label: string; href: string }; title: ReactNode; meta?: ReactNode }) {
  return (
    <header className="post-header">
      <Link className="post-board" to={board.href}>{board.label}</Link>
      <h1>{title}</h1>
      {meta ? <p className="post-meta">{meta}</p> : null}
    </header>
  );
}

export function FactList({ facts }: { facts: Array<readonly [string, ReactNode]> }) {
  return <dl className="fact-list">{facts.map(([name, value]) => <div key={name}><dt>{name}</dt><dd>{value}</dd></div>)}</dl>;
}
