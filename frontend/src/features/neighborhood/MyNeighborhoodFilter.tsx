import { Link, useSearchParams } from "react-router-dom";
import { useAuth } from "../../auth/AuthContext";

/** What the address asks for, once it is known who reads: the reader's neighborhood, or undefined for every post. */
export function useMyNeighborhoodFilter() {
  const [params, setParams] = useSearchParams();
  const { member } = useAuth();
  const own = member?.role === "MEMBER" ? member.neighborhoodId : null;
  const on = params.get("near") === "1" && Boolean(own);
  function toggle() {
    const next = new URLSearchParams(params);
    if (on) next.delete("near"); else next.set("near", "1");
    setParams(next);
  }
  return { neighborhoodId: on && own ? own : undefined, on, toggle, canUse: Boolean(own), /** Guests and moderators have no neighborhood of their own. */ available: member?.role === "MEMBER" };
}

export default function MyNeighborhoodFilter({ filter }: { filter: ReturnType<typeof useMyNeighborhoodFilter> }) {
  if (filter.canUse) return <button type="button" aria-pressed={filter.on} onClick={filter.toggle}>내 동네만</button>;
  return filter.available ? <Link to="/onboarding">내 동네 정하기</Link> : null;
}

/** For a list without other tabs: a lone pressed button would not show the way back. */
export function MyNeighborhoodToolbar({ filter }: { filter: ReturnType<typeof useMyNeighborhoodFilter> }) {
  if (!filter.available) return null;
  return (
    <div className="list-toolbar">
      <div role="group" aria-label="동네">
        <button type="button" aria-pressed={!filter.on} onClick={() => { if (filter.on) filter.toggle(); }}>전체</button>
        <MyNeighborhoodFilter filter={filter} />
      </div>
    </div>
  );
}
