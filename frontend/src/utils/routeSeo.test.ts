import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { applySeo } from "./routeSeo";

const nginx = readFileSync("../deploy/nginx.conf.template", "utf8");
const html = readFileSync("index.html", "utf8");

/** What an nginx `map $request_uri $name` block answers for an address. */
function mapped(name: string, uri: string): string {
  const block = new RegExp(`map \\$request_uri \\$${name} \\{\\n([\\s\\S]*?)\\n\\}`).exec(nginx)?.[1] ?? "";
  let value = "";
  for (const line of block.split("\n")) {
    const rule = /^\s+(default|~\*?\S+) "?(.*?)"?;$/.exec(line);
    if (!rule) continue;
    const [, pattern, answer] = rule;
    if (pattern === "default") { value = answer; continue; }
    const match = new RegExp(pattern.replace(/^~\*?/, ""), pattern.startsWith("~*") ? "i" : "").exec(uri);
    if (match) { value = answer.replace("$1", match[1] ?? ""); break; }
  }
  return value.replace("$townpet_animal", () => mapped("townpet_animal", uri));
}

/** Whether nginx answers an address with a page instead of a 404. */
function served(path: string) {
  return [...nginx.matchAll(/location (=|~) (?:"([^"]+)"|(\S+)) \{/g)]
    .some(([, kind, quoted, plain]) => kind === "=" ? plain === path : new RegExp(quoted ?? plain).test(path));
}

const meta = (key: string) => document.head.querySelector<HTMLMetaElement>(`meta[name="${key}"],meta[property="${key}"]`)?.content;

describe("page titles and descriptions for search engines", () => {
  // The descriptions once stopped being replaced because only index.html was reworded.
  it("lets nginx find every text it replaces in index.html", () => {
    const texts = [...nginx.matchAll(/sub_filter '([^']+)' '[^']*\$townpet/g)].map(([, text]) => text);
    expect(texts.length).toBeGreaterThan(4);
    for (const text of texts) expect(html).toContain(text);
  });

  it.each([
    "/", "/best", "/boards/all", "/boards/adoption", "/boards/lost-found", "/marketplace", "/lost-found", "/guides", "/gatherings",
    "/care", "/volunteer", "/reviews", "/hospital-reviews", "/animals/all", "/animals/dog", "/animals/cat", "/animals/parrot", "/animals/bird",
    "/animals/turtle", "/animals/lizard", "/animals/snake", "/animals/amphibian", "/animals/reptile", "/animals/small_animal",
    "/animals/aquarium_fish", "/animals/arthropod_insect", "/animals/unknown", "/lounges/breeds/POODLE",
  ])("says the same in nginx and in the app for %s", (path) => {
    applySeo({ pathname: path, search: "" });
    expect(document.title).toBe(mapped("townpet_page_title", path));
    expect(meta("description")).toBe(mapped("townpet_page_description", path));
    expect(meta("og:url")).toBe(`https://townpet.cloud${mapped("townpet_canonical_path", path)}`);
  });

  it.each([
    ["/login", "TownPet | 로그인"], ["/posts/new", "TownPet | 글쓰기"], ["/marketplace/new", "TownPet | 글쓰기"],
    ["/guest/posts/new", "TownPet | 비회원 글쓰기"], ["/notifications", "TownPet"],
  ])("names the page that only its own visitor sees at %s", (path, title) => {
    applySeo({ pathname: path, search: "" });
    expect(document.title).toBe(title);
    expect(meta("robots")).toBe("noindex,nofollow");
  });

  it("answers every route of the app with a page and other addresses with 404", () => {
    const app = readFileSync("src/App.tsx", "utf8");
    const routes = [...app.matchAll(/<Route path="(\/[^"]*)"/g)].map(([, path]) => path
      .replace(/:(\w+)/g, (_, name: string) => /Id$/.test(name) ? "0198f342-13d7-7000-8000-000000000005" : "some-code"));
    expect(routes.length).toBeGreaterThan(70);
    expect(routes.filter((path) => !served(path))).toEqual([]);
    expect(["/nope", "/posts/nope", "/wp-login.php", "/boards/all/x/y"].filter(served)).toEqual([]);
  });
});
