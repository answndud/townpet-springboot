import { animalLabel } from "../features/community/boards";

const SEO_BASE_URL = "https://townpet.cloud";
const PRIVATE_ROUTE_PREFIXES = [
  "/admin", "/profile", "/notifications", "/my-posts", "/my-activity", "/following", "/saved", "/bookmarks",
  "/login", "/signup", "/password", "/verify-email", "/unsubscribe", "/onboarding", "/corrections/new", "/contact",
  "/adoptions/new", "/marketplace/new", "/gatherings/new", "/care/new", "/volunteer/new", "/hospital-reviews/new",
  "/lost-found/new", "/lost/new", "/posts/new", "/guest/posts/new",
  "/campaigns/neighborhood-map",
];
const SEARCH_PATHS = new Set(["/search", "/search/guest"]);
const UTILITY_NOINDEX_PATHS = new Set(["/terms", "/privacy"]);
const CANONICAL_ALIASES: Record<string, string> = {
  "/commercial": "/marketplace",
  "/users": "/members",
  "/lost/new": "/lost-found/new",
};
/** These boards list the same posts as the page of their own. */
const DUPLICATE_BOARD = /^\/boards\/(lost-found|gatherings|marketplace|care|hospital-reviews|volunteer)\/?$/;
const DEFAULT_DESCRIPTION = "강아지, 고양이, 새, 파충류 이야기와 동네 거래·모임·돌봄·분실 소식을 나누는 반려생활 커뮤니티입니다.";

function upsertMeta(attribute: "name" | "property", key: string, content: string) {
  let element = document.head.querySelector<HTMLMetaElement>(`meta[${attribute}="${key}"]`);
  if (!element) {
    element = document.createElement("meta");
    element.setAttribute(attribute, key);
    document.head.appendChild(element);
  }
  element.content = content;
}

/** Sets the title, description and address of the page for search engines; nginx sends the same ones first. */
export function applySeo(location: { pathname: string; search: string }) {
  const rawPath = location.pathname || "/";
  const canonicalPath = (Object.entries(CANONICAL_ALIASES).find(([alias]) => rawPath === alias || rawPath.startsWith(`${alias}/`))
    ? rawPath.replace(/^\/commercial(?=\/|$)/, "/marketplace").replace(/^\/users(?=\/|$)/, "/members").replace(/^\/lost\/new$/, "/lost-found/new")
    : rawPath.replace(DUPLICATE_BOARD, "/$1")).replace(/\/$/, "") || "/";
  const isPrivate = PRIVATE_ROUTE_PREFIXES.some((prefix) => rawPath === prefix || rawPath.startsWith(`${prefix}/`));
  const isSearch = SEARCH_PATHS.has(rawPath);
  const isUtility = UTILITY_NOINDEX_PATHS.has(rawPath);
  const hasQuery = new URLSearchParams(location.search).size > 0;
  const noindex = isPrivate || isSearch || isUtility || hasQuery || rawPath === "/404";
  const animalCode = /^\/animals\/([^/]+)/.exec(rawPath)?.[1].toUpperCase() ?? "";
  const label = animalCode === "ALL" ? "전체 동물" : animalLabel(animalCode);
  const animal = label === animalCode ? "반려동물" : label; // An unknown code has no label.
  const titleByPath: Array<[string, string, string]> = [
    ["/", "우리 동네 반려생활 정보", DEFAULT_DESCRIPTION],
    ["/terms", "이용약관", "TownPet 이용약관"],
    ["/privacy", "개인정보 처리방침", "TownPet 개인정보 처리방침"],
    ["/best", "인기 게시글", "추천을 많이 받은 반려생활 글을 모았습니다."],
    ["/boards", "공개 커뮤니티 게시판", "입양, 분실·목격, 모임, 거래, 돌봄, 봉사 글을 한곳에서 볼 수 있습니다."],
    ["/marketplace", "동네 거래", "이웃끼리 반려용품을 사고팔거나 나누는 게시판입니다."],
    ["/lost-found", "찾습니다 (분실·목격)", "잃어버린 동물과 보호 중인 동물을 알리는 게시판입니다."],
    ["/notices", "공지", "TownPet 운영자가 알리는 소식입니다."],
    ["/guides", "지역 가이드", "병원, 산책, 복지처럼 동네에서 필요한 정보를 모았습니다."],
    ["/gatherings", "동네 모임", "산책이나 정보 나눔처럼 직접 만나는 동네 모임을 찾는 게시판입니다."],
    ["/care", "이웃 돌봄", "이웃에게 반려동물 돌봄을 부탁하고 도와주는 게시판입니다."],
    ["/volunteer", "봉사 기회", "보호소와 동네의 반려동물 봉사 모집 글을 모았습니다."],
    ["/hospital-reviews", "동물병원 후기", "직접 다녀온 동물병원의 진료와 응대 후기를 볼 수 있습니다."],
  ];
  const dynamicTitleByPath: Array<[RegExp, string, string]> = [
    [/^\/boards\/adoption(?:\/|$)/, "입양 게시판", "가족을 기다리는 동물의 입양 글을 모은 게시판입니다."],
    [/^\/boards(?:\/|$)/, "공개 커뮤니티 게시판", "입양, 분실·목격, 모임, 거래, 돌봄, 봉사 글을 한곳에서 볼 수 있습니다."],
    [/^\/animals(?:\/|$)/, `${animal} 게시판`, `${animal} 자유글, 질문, 자랑, 용품 후기를 나누는 게시판입니다.`],
    [/^\/towns(?:\/|$)/, "지역 반려생활", "지역별 입양, 거래, 가이드 정보를 볼 수 있습니다."],
    [/^\/lounges\/breeds(?:\/|$)/, "품종 커뮤니티", "품종별 반려생활 글을 모았습니다."],
    [/^\/posts\/[^/]+$/, "공개 게시글", "반려생활 커뮤니티 게시글"],
    [/^\/adoptions\/[^/]+$/, "입양 정보", "반려동물 입양 정보"],
    [/^\/marketplace\/[^/]+$/, "동네 거래 정보", "반려동물 용품 거래·나눔"],
    [/^\/lost-found\/[^/]+$/, "분실·목격 정보", "반려동물 분실·목격 정보"],
    [/^\/gatherings\/[^/]+$/, "동네 모임 정보", "지역 반려생활 모임"],
    [/^\/care\/[^/]+$/, "이웃 돌봄 정보", "반려동물 돌봄 요청"],
    [/^\/volunteer\/[^/]+$/, "봉사 정보", "반려동물 봉사 모집"],
    [/^\/hospital-reviews\/[^/]+$/, "병원 후기", "동물병원 진료와 응대 후기"],
    [/^\/guides\/[^/]+$/, "지역 가이드", "지역 병원·산책·복지 정보"],
    [/^\/members\/[^/]+$/, "공개 회원 프로필", "TownPet 공개 회원 프로필"],
    [/^\/users\/[^/]+$/, "공개 회원 프로필", "TownPet 공개 회원 프로필"],
  ];
  const match = titleByPath.find(([path]) => rawPath === path || (path !== "/" && rawPath.startsWith(`${path}/`)));
  const dynamicMatch = dynamicTitleByPath.find(([path]) => path.test(rawPath));
  const title = match?.[1] ?? (noindex ? "TownPet" : "반려생활 커뮤니티");
  const resolvedTitle = dynamicMatch?.[1] ?? title;
  const description = dynamicMatch?.[2] ?? match?.[2] ?? DEFAULT_DESCRIPTION;
  document.title = `TownPet | ${resolvedTitle}`;
  upsertMeta("name", "description", description);
  upsertMeta("name", "robots", noindex ? "noindex,nofollow" : "index,follow");
  upsertMeta("property", "og:title", document.title);
  upsertMeta("property", "og:description", description);
  upsertMeta("property", "og:url", `${SEO_BASE_URL}${canonicalPath}`);
  upsertMeta("property", "og:locale", "ko_KR");
  upsertMeta("property", "og:image:alt", "TownPet 공개 반려생활 커뮤니티");
  upsertMeta("name", "twitter:card", "summary");
  upsertMeta("name", "twitter:title", document.title);
  upsertMeta("name", "twitter:description", description);
  upsertMeta("name", "twitter:image", `${SEO_BASE_URL}/share.png`);
  let canonical = document.head.querySelector<HTMLLinkElement>('link[rel="canonical"]');
  if (!canonical) {
    canonical = document.createElement("link");
    canonical.rel = "canonical";
    document.head.appendChild(canonical);
  }
  canonical.href = `${SEO_BASE_URL}${canonicalPath}`;
}
