import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";

const PUBLISHER = "00000000-0000-4000-8000-000000000201";
const past = { id: "0198f342-13d7-7000-8000-000000000701", publisherMemberId: PUBLISHER, title: "보호소 산책 봉사", description: "산책을 돕습니다.", organization: "보호소", location: "마포구", startsAt: "2026-01-01T00:00:00Z", capacity: 5, status: "OPEN", createdAt: "2025-12-01T00:00:00Z", updatedAt: "2025-12-01T00:00:00Z", version: 0 };
const review = { id: "0198f342-13d7-7000-8000-000000000702", authorMemberId: PUBLISHER, hospitalName: "망원 동물병원", address: "마포구", rating: 4, body: "설명이 자세했습니다.", createdAt: "2026-01-01T00:00:00Z", updatedAt: "2026-01-01T00:00:00Z", version: 0 };
const json = (body: unknown, status = 200) => Promise.resolve(new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } }));

function open(address: string, signedIn: boolean) {
  vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => {
    const path = String(input);
    if (path.endsWith("/members/me")) return signedIn ? json({ id: PUBLISHER, nickname: "demo", role: "MEMBER", pets: [] }) : json({}, 401);
    if (path.endsWith("/applications")) return json([{ id: "a1", applicantMemberId: review.id, applicantNickname: "지원자", message: "갈게요", status: "PENDING", createdAt: past.createdAt }]);
    if (path.endsWith(past.id)) return json(past);
    if (path.endsWith(review.id)) return json(review);
    if (path.includes("/api/v1/hospital-reviews?")) return json({ items: [review], nextCursor: null });
    return json([]);
  }));
  render(<MemoryRouter initialEntries={[address]}><App /></MemoryRouter>);
}

afterEach(() => vi.unstubAllGlobals());

describe("volunteer posts and hospital reviews", () => {
  it("shows the publisher who applied after the day has passed, also from an old notification", async () => {
    open(`/volunteer?comments=${past.id}`, true);
    expect(await screen.findByText("갈게요")).toBeInTheDocument();
    expect(screen.getByText("지난 봉사")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "수락" })).not.toBeInTheDocument();
  });

  it("lists a review in one row that leads to its page", async () => {
    open("/hospital-reviews", false);
    const link = await screen.findByRole("link", { name: review.hospitalName });
    expect(link).toHaveAttribute("href", `/hospital-reviews/${review.id}`);
    expect(screen.queryByText(review.body)).not.toBeInTheDocument();
    link.click();
    expect(await screen.findByText(review.body)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "신고" })).toBeInTheDocument();
  });
});
