import { Link } from "react-router-dom";
import { gatheringApi, marketplaceApi, type Gathering, type MarketplaceListing } from "../api/client";
import { useAuth } from "../auth/AuthContext";
import { useAbortableRequest } from "../hooks/useAbortableRequest";
import { formatMonthDay } from "../utils/date";
import { SectionHeading } from "./PostRows";

function price(listing: MarketplaceListing) {
  if (listing.kind === "SHARE") return "무료 나눔";
  return listing.priceKrw === null ? "" : `${listing.priceKrw.toLocaleString("ko-KR")}원`;
}

/** Side content is extra: when one part cannot be loaded, it is left out and the page still works. */
export default function BoardSidebar() {
  const { status } = useAuth();
  const { data: gatherings } = useAbortableRequest<Gathering[]>((signal) => gatheringApi.list(signal), []);
  const { data: listings } = useAbortableRequest<MarketplaceListing[]>((signal) => marketplaceApi.list(undefined, 4, signal), []);
  const upcoming = (Array.isArray(gatherings) ? gatherings : [])
    .filter((item) => Date.parse(item.startsAt) > Date.now())
    .sort((a, b) => Date.parse(a.startsAt) - Date.parse(b.startsAt))
    .slice(0, 3);
  const market = Array.isArray(listings) ? listings : [];
  return (
    <aside className="board-sidebar" aria-label="모임과 거래">
      {status === "anonymous" ? (
        <section className="login-box">
          <Link className="button button-primary" to="/login">로그인</Link>
          <p>로그인하지 않아도 글을 읽고 쓸 수 있어요. <Link to="/signup">회원가입</Link></p>
        </section>
      ) : null}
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
