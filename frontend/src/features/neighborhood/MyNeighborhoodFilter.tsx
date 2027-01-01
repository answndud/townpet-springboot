import { Link, useLocation, useSearchParams } from "react-router-dom";
import { useAuth } from "../../auth/AuthContext";
import { catalogApi, type Neighborhood } from "../../api/client";
import { useAbortableRequest } from "../../hooks/useAbortableRequest";

/** The neighborhood a "?town=" address asks for. */
export function townOf(params: URLSearchParams) {
  const town = params.get("town") ?? "";
  return /^[0-9a-f-]{36}$/i.test(town) ? town : "";
}

/**
 * What the address asks for, once it is known who reads: a neighborhood chosen from the list of all of them, the
 * reader's own, or undefined for every post.
 */
export function useMyNeighborhoodFilter() {
  const [params, setParams] = useSearchParams();
  const { pathname } = useLocation();
  const { member } = useAuth();
  const { data: neighborhoods } = useAbortableRequest<Neighborhood[]>((signal) => townOf(params) ? catalogApi.neighborhoods(signal) : Promise.resolve([]), [townOf(params)]);
  const own = member?.role === "MEMBER" ? member.neighborhoodId : null;
  const town = townOf(params);
  const mine = !town && params.get("near") === "1" && Boolean(own);
  function paramsFor(near: boolean) {
    const next = new URLSearchParams(params);
    next.delete("town");
    if (near) next.set("near", "1"); else next.delete("near");
    return next;
  }
  return {
    neighborhoodId: town || (mine && own ? own : undefined),
    on: Boolean(town) || mine,
    mine,
    town: town ? neighborhoods?.find((item) => item.id === town)?.name ?? "고른 동네" : null,
    /** How an empty list calls the neighborhood. */
    label: town ? "이 동네" : "내 동네",
    choose: (near: boolean) => setParams(paramsFor(near)),
    /** Where a member without a neighborhood picks one, to come back to this list narrowed to it. */
    settingHref: `/onboarding?next=${encodeURIComponent(`${pathname}?${paramsFor(true)}`)}`,
    canUse: Boolean(own),
    /** Guests and moderators have no neighborhood of their own. */
    available: Boolean(town) || member?.role === "MEMBER",
    member: member?.role === "MEMBER",
  };
}

export default function MyNeighborhoodFilter({ filter }: { filter: ReturnType<typeof useMyNeighborhoodFilter> }) {
  return (
    <>
      {filter.town ? <button type="button" aria-pressed onClick={() => filter.choose(false)}>{filter.town}만</button> : null}
      {filter.canUse ? <button type="button" aria-pressed={filter.mine} onClick={() => filter.choose(!filter.mine)}>내 동네만</button>
        : filter.member ? <Link to={filter.settingHref}>내 동네 정하기</Link> : null}
    </>
  );
}

/** For a list without other tabs: a lone pressed button would not show the way back. */
export function MyNeighborhoodToolbar({ filter }: { filter: ReturnType<typeof useMyNeighborhoodFilter> }) {
  if (!filter.available) return null;
  return (
    <div className="list-toolbar">
      <div role="group" aria-label="동네">
        <button type="button" aria-pressed={!filter.on} onClick={() => { if (filter.on) filter.choose(false); }}>전체</button>
        <MyNeighborhoodFilter filter={filter} />
      </div>
    </div>
  );
}
