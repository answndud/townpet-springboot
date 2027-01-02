const loadCommunity = () => import("./features/community/AnimalCommunityPage");
const loadMarketplace = () => import("./features/marketplace/MarketplacePages");

// A key also covers the paths below it; the most specific key wins.
const ROUTE_PRELOADERS = new Map<string, () => Promise<unknown>>([
  ["/best", () => import("./BestPage")],
  ["/animals", loadCommunity],
  ["/boards", loadCommunity],
  // CommonBoardPage renders the redirect to /marketplace, so the click needs both chunks.
  ["/boards/marketplace", () => Promise.all([loadCommunity(), loadMarketplace()])],
  ["/marketplace", loadMarketplace],
  ["/lost-found", () => import("./features/lostfound/LostFoundPages")],
  ["/care", () => import("./features/care/CarePages")],
  ["/reviews", () => import("./features/community/ReviewsPage")],
  ["/hospital-reviews", () => import("./features/welfare/HospitalReviewPages")],
  ["/gatherings", () => import("./features/gathering/GatheringPages")],
]);

export function matchPreloadPath(href: string): string | null {
  let path = href.split(/[?#]/, 1)[0];
  while (path && !ROUTE_PRELOADERS.has(path)) path = path.slice(0, path.lastIndexOf("/"));
  return path || null;
}

export function preloadRoute(href: string) {
  const path = matchPreloadPath(href);
  // Best effort: the navigation itself imports the chunk again and reports a real failure.
  if (path) ROUTE_PRELOADERS.get(path)?.().catch(() => undefined);
}
