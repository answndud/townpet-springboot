import { expect, test } from "@playwright/test";

test.beforeEach(async ({ page }) => {
  await page.route("**/api/v1/members/me", route => route.fulfill({status:401,contentType:"application/json",body:"{}"}));
  await page.route("**/api/v1/discovery/**", route => route.fulfill({contentType:"application/json",body:JSON.stringify({items:[],page:{hasNext:false,nextCursor:null}})}));
});

test("board navigation, search and login stay reachable on desktop and phone", async ({ page }) => {
  await page.route("**/api/v1/local-resources*", route => route.fulfill({contentType:"application/json",body:"[]"}));
  await page.goto("/");
  await expect(page.getByRole("link",{name:"TownPet 홈으로 이동",exact:true})).toHaveText("TownPet");
  const boards = page.getByRole("navigation",{name:"게시판",exact:true});
  await expect(boards.getByRole("link",{name:"전체",exact:true})).toHaveAttribute("aria-current","page");
  await page.getByRole("searchbox",{name:"글 검색"}).fill("산책");
  await page.getByRole("searchbox",{name:"글 검색"}).press("Enter");
  await expect(page.getByRole("heading",{name:"‘산책’ 검색 결과"})).toBeVisible();

  await page.setViewportSize({width:390,height:844});
  await page.goto("/");
  await expect(page.getByRole("searchbox",{name:"글 검색"})).toBeHidden();
  await page.getByRole("button",{name:"검색창 열기"}).click();
  await expect(page.getByRole("searchbox",{name:"글 검색"})).toBeFocused();
  await expect(page.getByTestId("header-login-link-home")).toBeVisible();
  await boards.getByRole("link",{name:"가이드",exact:true}).click();
  await expect(page.getByRole("heading",{name:"우리 동네 반려생활 가이드"})).toBeVisible();
  await expect(boards.getByRole("link",{name:"가이드",exact:true})).toBeInViewport();
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBeTruthy();
});

test("anonymous member-write entry redirects to login with its return path", async ({ page }) => {
  await page.goto("/marketplace/new");
  await expect(page.getByRole("heading",{name:"로그인",exact:true})).toBeVisible();
  expect(new URL(page.url()).searchParams.get("next")).toBe("/marketplace/new");
});

test("volunteer opportunities load publicly with a clear login action", async ({ page }) => {
  const opportunity = {
      id: "0198f342-13d7-7000-8000-000000000701",
      title: "보호소 산책 봉사",
      description: "보호소 동물의 산책을 돕습니다.",
      organization: "마포 반려동물 보호소",
      location: "서울 마포구",
      startsAt: new Date(Date.now() + 7 * 86_400_000).toISOString(),
      capacity: 8,
      status: "OPEN",
  };
  await page.route("**/api/v1/volunteer?*", route => route.fulfill({ json: { items: [opportunity], nextCursor: null } }));
  await page.route(`**/api/v1/volunteer/${opportunity.id}`, route => route.fulfill({ json: opportunity }));

  await page.goto("/volunteer");
  await expect(page.getByRole("heading", { name: "봉사 기회", exact: true })).toBeVisible();
  await page.getByRole("link", { name: "보호소 산책 봉사" }).click();
  await expect(page.getByRole("heading", { name: "보호소 산책 봉사" })).toBeVisible();
  await expect(page.getByRole("main").getByRole("link", { name: "로그인하고 신청하기" })).toHaveAttribute("href", `/login?next=/volunteer/${opportunity.id}`);
});

test("unknown direct URLs render TownPet's not-found page", async ({ page }) => {
  await page.goto("/this-page-does-not-exist");
  await expect(page.getByRole("heading", { name: "페이지를 찾을 수 없습니다" })).toBeVisible();
  await expect(page.getByRole("link", { name: "홈으로 돌아가기" })).toHaveAttribute("href", "/");
});
