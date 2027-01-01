import type { ReactNode } from "react";
import { Link, useLocation } from "react-router-dom";
import { gatheringApi, marketplaceApi, type MarketplaceListing } from "../api/client";
import { useAuth } from "../auth/AuthContext";
import { useAbortableRequest } from "../hooks/useAbortableRequest";
import { formatMonthDay } from "../utils/date";
import { useNextQuery } from "../utils/nextPath";
import { SectionHeading } from "./PostRows";

function price(listing: MarketplaceListing) {
  if (listing.kind === "SHARE") return "무료 나눔";
  return listing.priceKrw == null ? "" : `${listing.priceKrw.toLocaleString("ko-KR")}원`;
}

/** Side content is extra: a part that cannot be loaded, or that repeats the list on the page, is left out. `lead` comes first. */
export default function BoardSidebar({ lead }: { lead?: ReactNode }) {
  const { status } = useAuth();
  const { pathname } = useLocation();
  const next = useNextQuery();
  const onGatherings = pathname === "/gatherings";
  const onMarketplace = pathname === "/marketplace" || pathname === "/commercial";
  const { data: gatherings } = useAbortableRequest((signal) => onGatherings ? Promise.resolve(null) : gatheringApi.list({ limit: 3 }, signal), [onGatherings]);
  const { data: listings } = useAbortableRequest((signal) => onMarketplace ? Promise.resolve(null) : marketplaceApi.list({ limit: 4 }, signal), [onMarketplace]);
  const upcoming = (gatherings?.items ?? []).filter((item) => Date.parse(item.startsAt) > Date.now());
  const market = listings?.items ?? [];
  return (
    <aside className="board-sidebar" aria-label="모임과 거래">
      {status === "anonymous" ? (
        <section className="login-box">
          <Link className="button button-soft" to={`/login${next}`}>로그인</Link>
          <p>로그인하지 않아도 글을 읽고 쓸 수 있어요. <Link to={`/signup${next}`}>회원가입</Link></p>
        </section>
      ) : null}
      {lead}
      {upcoming.length ? (
        <section>
          <SectionHeading title="다가오는 모임" href="/gatherings" />
          <ul>{upcoming.map((item) => <li key={item.id}><Link to={`/gatherings/${item.id}`}><span>{item.title}</span><small>{formatMonthDay(item.startsAt)}</small></Link></li>)}</ul>
        </section>
      ) : null}
      {market.length ? (
        <section>
          <SectionHeading title="거래" href="/marketplace" />
          <ul>{market.map((item) => <li key={item.id}><Link to={`/marketplace/${item.id}`}><span>{item.title}</span><small>{price(item)}</small></Link></li>)}</ul>
        </section>
      ) : null}
    </aside>
  );
}
