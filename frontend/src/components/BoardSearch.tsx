export type SearchField = "ALL" | "TITLE" | "BODY";

export function searchFieldOf(value: string | null): SearchField {
  return value === "TITLE" || value === "BODY" ? value : "ALL";
}

/** Searches one board. Leave out `field` where the list can only be searched as a whole. */
export default function BoardSearch({ label, inputLabel, query, field, onSearch }: { label: string; inputLabel: string; query: string; field?: SearchField; onSearch: (query: string, field: SearchField) => void }) {
  return (
    <form className="board-search" key={`${query}|${field}`} aria-label={label} onSubmit={(event) => {
      event.preventDefault();
      const form = new FormData(event.currentTarget);
      onSearch(String(form.get("q") ?? "").trim(), searchFieldOf(String(form.get("searchField"))));
    }}>
      {field ? (
        <select aria-label="검색 위치" name="searchField" defaultValue={field}>
          <option value="ALL">제목+내용</option><option value="TITLE">제목</option><option value="BODY">내용</option>
        </select>
      ) : null}
      <input type="search" aria-label={inputLabel} name="q" defaultValue={query} />
      <button className="button button-soft" type="submit">검색</button>
    </form>
  );
}
