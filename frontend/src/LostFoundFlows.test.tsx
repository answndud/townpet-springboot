import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter, useNavigate } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";

function response(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

const alert = { animalKind: "DOG",
  id: "0198f342-13d7-7000-8000-000000000401",
  reporterMemberId: "00000000-0000-4000-8000-000000000201",
  kind: "LOST",
  status: "ACTIVE",
  title: "Mango를 찾습니다",
  description: "공원 근처에서 마지막으로 봤어요.",
  lastSeenAt: "2026-08-10T09:00:00Z",
  approximateLocation: { latitude: 37.55, longitude: 126.91 },
  resolutionOutcome: null,
  closeReason: null,
  createdAt: "2026-08-10T09:00:00Z",
  updatedAt: "2026-08-10T09:00:00Z",
  version: 0,
};

const neighborhoods = [["busan-haeundaegu", "부산 해운대구"], ["seoul-mapogu", "서울 마포구"], ["seoul-jongnogu", "서울 종로구"]].map(([slug, name]) => ({ id: slug, slug, name }));

afterEach(() => vi.unstubAllGlobals());

const MAPO = "00000000-0000-4000-8000-000000000101";
let goBack: () => void = () => undefined;
function Back() {
  const navigate = useNavigate();
  goBack = () => void navigate(-1);
  return null;
}

describe("LostFound journeys", () => {
  it("searches a named region without requesting or exposing exact coordinates", async () => {
    const fetchMock = vi.fn<typeof fetch>(input => String(input).endsWith("/api/v1/members/me")
      ? Promise.resolve(response({detail:"Unauthorized"},401)) : Promise.resolve(response(String(input).endsWith("/neighborhoods") ? neighborhoods.map((item) => item.slug === "seoul-mapogu" ? { ...item, id: MAPO } : item) : String(input).endsWith(alert.id) ? alert : String(input).includes("/lost-found/alerts?") ? { items: [alert], nextCursor: String(input).includes("cursor=") ? null : "more" } : [])));
    vi.stubGlobal("fetch",fetchMock);
    render(<MemoryRouter initialEntries={["/lost-found"]}><App /><Back /></MemoryRouter>);
    expect(await screen.findByRole("link",{name:"Mango를 찾습니다"})).toBeInTheDocument();
    expect(screen.queryByLabelText("위도")).not.toBeInTheDocument();
    fireEvent.click(await screen.findByRole("button",{name:"더 보기"}));
    await waitFor(()=>expect(fetchMock).toHaveBeenCalledWith("/api/v1/lost-found/alerts?limit=30&cursor=more",expect.anything()));
    fireEvent.change(screen.getByRole("combobox",{name:"동물"}),{target:{value:"CAT"}});
    fireEvent.change(await screen.findByRole("combobox",{name:"동네"}),{target:{value:"서울"}});
    fireEvent.change(screen.getByRole("combobox",{name:"시·군·구"}),{target:{value:MAPO}});
    fireEvent.change(screen.getByRole("combobox",{name:"검색 거리"}),{target:{value:"5000"}});
    fireEvent.click(screen.getByRole("button",{name:"찾기"}));
    await waitFor(()=>expect(fetchMock).toHaveBeenCalledWith(expect.stringContaining(`animalKind=CAT&neighborhoodId=${MAPO}&radiusMeters=5000`),expect.anything()));

    // The post and back again: the same search.
    fireEvent.click(await screen.findByRole("link",{name:"Mango를 찾습니다"}));
    await waitFor(()=>expect(screen.queryByRole("combobox",{name:"동물"})).not.toBeInTheDocument());
    act(()=>goBack());
    expect(await screen.findByRole("combobox",{name:"동물"})).toHaveValue("CAT");
    expect(await screen.findByRole("combobox",{name:"시·군·구"})).toHaveValue(MAPO);
    expect(screen.getByRole("combobox",{name:"검색 거리"})).toHaveValue("5000");
  });

  it("starts with the member's own neighborhood until they ask for everywhere", async () => {
    const searches: string[] = [];
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ id: alert.reporterMemberId, nickname: "demo", role: "MEMBER", neighborhoodId: MAPO, pets: [] }));
      if (path.endsWith("/neighborhoods")) return Promise.resolve(response([{ id: MAPO, slug: "seoul-mapogu", name: "서울 마포구" }]));
      if (path.includes("/lost-found/alerts?")) { searches.push(path.split("?")[1]); return Promise.resolve(response({ items: [alert], nextCursor: null })); }
      return Promise.resolve(response([]));
    }));
    render(<MemoryRouter initialEntries={["/lost-found"]}><App /></MemoryRouter>);

    fireEvent.change(await screen.findByRole("combobox", { name: "동네" }), { target: { value: "" } });
    fireEvent.click(screen.getByRole("button", { name: "찾기" }));
    await waitFor(() => expect(searches).toHaveLength(2));
    expect(searches[0]).toContain(`neighborhoodId=${MAPO}&radiusMeters=10000`);
    expect(searches[1]).not.toContain("neighborhoodId");
  });

  const sighting = { id: "0198f342-13d7-7000-8000-000000000501", alertId: alert.id, reporterMemberId: "00000000-0000-4000-8000-000000000202", reporterNickname: "demo", version: 0, seenAt: "2026-08-10T10:00:00Z", description: "골목에서 걸어갔어요.", approximateLocation: { latitude: 37.555, longitude: 126.905 }, createdAt: "2026-08-10T10:05:00Z" };

  function stubDetail(session: Response) {
    let sent = false;
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(session);
      if (path.endsWith("/neighborhoods")) return Promise.resolve(response(neighborhoods));
      if (path.includes("/sightings")) {
        if (init?.method === "POST") sent = true;
        return Promise.resolve(init?.method === "POST" ? response(sighting, 201) : response(sent ? [sighting] : []));
      }
      if (path.endsWith(alert.id)) return Promise.resolve(response({ ...alert, reporterNickname: "성산동보리" }));
      return Promise.resolve(response(path.endsWith("/csrf") ? { headerName: "X-CSRF-TOKEN", parameterName: "_csrf", token: "test" } : []));
    });
    vi.stubGlobal("fetch", fetchMock);
    render(<MemoryRouter initialEntries={[`/lost-found/${alert.id}`]}><App /></MemoryRouter>);
    return fetchMock;
  }

  it("reports a sighting by neighbourhood name and never sends an exact location", async () => {
    const fetchMock = stubDetail(response({ id: "00000000-0000-4000-8000-000000000202", nickname: "demo", role: "MEMBER", pets: [] }));
    const form = within(await screen.findByRole("form", { name: "목격 제보" }));

    fireEvent.click(form.getByRole("button", { name: "제보 등록" }));
    expect(form.getByRole("alert")).toHaveTextContent("동네에서 봤는지 골라 주세요");

    fireEvent.click(form.getByRole("radio", { name: "망원동" }));
    fireEvent.change(form.getByLabelText("어떤 모습이었나요?"), { target: { value: sighting.description } });
    fireEvent.click(form.getByRole("button", { name: "제보 등록" }));

    expect(await screen.findByText(sighting.description, { selector: "li p" })).toBeInTheDocument();
    const post = fetchMock.mock.calls.find(([input, init]) => String(input).includes("/sightings") && init?.method === "POST");
    const body = JSON.parse(String(post?.[1]?.body));
    expect(Object.keys(body).sort()).toEqual(["description", "latitude", "longitude", "neighborhoodId", "seenAt"]);
    expect(body).toMatchObject({ neighborhoodId: "seoul-mapogu", latitude: 37.556, longitude: 126.905 });

    const item = within(document.getElementById(`sighting-${sighting.id}`)!);
    fireEvent.click(item.getByRole("button", { name: "수정" }));
    fireEvent.change(item.getByLabelText("어떤 모습이었나요?"), { target: { value: "역 쪽으로 갔어요." } });
    fireEvent.click(item.getByRole("button", { name: "수정 저장" }));
    await waitFor(() => expect(fetchMock.mock.calls.some(([, init]) => init?.method === "PUT")).toBe(true));
    const put = fetchMock.mock.calls.find(([, init]) => init?.method === "PUT");
    expect(Object.keys(JSON.parse(String(put?.[1]?.body))).sort()).toEqual(["description", "seenAt", "version"]);
  });

  it("lets the author edit the post and keeps the place that was not chosen again", async () => {
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ id: alert.reporterMemberId, nickname: "demo", role: "MEMBER", pets: [] }));
      if (path.endsWith(alert.id)) return Promise.resolve(response({ ...alert, title: init?.method === "PUT" ? "망고를 찾습니다" : alert.title }));
      return Promise.resolve(response(path.endsWith("/csrf") ? { headerName: "X-CSRF-TOKEN", parameterName: "_csrf", token: "test" } : []));
    });
    vi.stubGlobal("fetch", fetchMock);
    render(<MemoryRouter initialEntries={[`/lost-found/${alert.id}`]}><App /></MemoryRouter>);

    fireEvent.click(await screen.findByRole("link", { name: "수정" }));
    fireEvent.change(await screen.findByLabelText("제목"), { target: { value: "망고를 찾습니다" } });
    fireEvent.click(screen.getByRole("button", { name: "수정 저장" }));

    await waitFor(() => expect(fetchMock.mock.calls.some(([, init]) => init?.method === "PUT")).toBe(true));
    const put = fetchMock.mock.calls.find(([, init]) => init?.method === "PUT");
    const body = JSON.parse(String(put?.[1]?.body));
    expect(body).toMatchObject({ title: "망고를 찾습니다", version: alert.version });
    expect(body).not.toHaveProperty("latitude");
    expect(await screen.findByRole("link", { name: "수정" })).toBeInTheDocument();
  });

  it("takes any city or district for a new post without asking for numbers", async () => {
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({ id: alert.reporterMemberId, nickname: "demo", role: "MEMBER", pets: [] }));
      if (path.endsWith("/neighborhoods")) return Promise.resolve(response(neighborhoods));
      const posted = { ...alert, approximateLocation: null, neighborhoodName: "부산 해운대구" };
      if (path.endsWith(alert.id) || init?.method === "POST") return Promise.resolve(response(posted, init?.method === "POST" ? 201 : 200));
      return Promise.resolve(response(path.endsWith("/csrf") ? { headerName: "X-CSRF-TOKEN", parameterName: "_csrf", token: "test" } : []));
    });
    vi.stubGlobal("fetch", fetchMock);
    render(<MemoryRouter initialEntries={["/lost-found/new"]}><App /></MemoryRouter>);

    fireEvent.change(await screen.findByRole("combobox", { name: "마지막으로 본 동네" }), { target: { value: "부산" } });
    expect(screen.queryByLabelText("위도")).not.toBeInTheDocument();
    expect(screen.getByRole("radio", { name: "강아지" })).not.toBeChecked();
    fireEvent.click(screen.getByRole("radio", { name: "앵무새" }));
    fireEvent.change(screen.getByLabelText("제목"), { target: { value: alert.title } });
    fireEvent.change(screen.getByLabelText("설명"), { target: { value: alert.description } });
    fireEvent.click(screen.getByRole("button", { name: "등록" }));

    expect(await screen.findByText("부산 해운대구", { selector: "dd" })).toBeInTheDocument();
    const post = fetchMock.mock.calls.find(([input, init]) => String(input).endsWith("/lost-found/alerts") && init?.method === "POST");
    const body = JSON.parse(String(post?.[1]?.body));
    expect(body).toMatchObject({ animalKind: "PARROT", neighborhoodId: "busan-haeundaegu" });
    expect(body).not.toHaveProperty("latitude");
  });

  it("sends a guest to log in before reporting and brings them back to the form", async () => {
    stubDetail(response({ detail: "Unauthorized" }, 401));

    expect(await screen.findByRole("link", { name: "로그인하고 제보하기" })).toHaveAttribute("href", `/login?next=/lost-found/${alert.id}/sightings/new`);
    expect(screen.queryByRole("form", { name: "목격 제보" })).not.toBeInTheDocument();
  });
});
