import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { StrictMode } from "react";
import { MemoryRouter, useLocation } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import PasswordResetPage from "./PasswordResetPage";
import { rememberNext, takeNext } from "./utils/nextPath";
import VerifyEmailPage from "./VerifyEmailPage";

function Where() {
  return <p>at {useLocation().pathname}</p>;
}

function response(body: unknown, status = 200) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: body === undefined ? undefined : { "content-type": "application/json" },
  });
}

afterEach(() => {
  document.cookie = "XSRF-TOKEN=; Max-Age=0; path=/";
  vi.unstubAllGlobals();
});

describe("Credentials journeys", () => {
  it("offers sign-up on the login page", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>(input => String(input).endsWith("/api/v1/members/me")
      ? Promise.resolve(response({ detail: "Unauthorized" }, 401))
      : Promise.resolve(response({}))));

    render(<MemoryRouter initialEntries={["/login"]}><App /></MemoryRouter>);

    expect(await screen.findByRole("heading", { name: "로그인" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "회원가입" })).toHaveAttribute("href", "/signup");
  });

  it("signs up and points a taken nickname out", async () => {
    let refusal: string | null = "NICKNAME_TAKEN";
    let version = 1;
    const bodies: unknown[] = [];
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response({}, 401));
      if (path.endsWith("/api/v1/auth/registrations")) {
        bodies.push(JSON.parse(String(init?.body)));
        return Promise.resolve(refusal ? response({ code: refusal }, 409) : response(undefined, 202));
      }
      if (path.includes("/api/v1/policies/")) return Promise.resolve(response({ title: "문서", body: "본문", version, publishedAt: null }));
      return Promise.resolve(response({}));
    }));
    document.cookie = "XSRF-TOKEN=test-token; path=/";
    render(<MemoryRouter initialEntries={["/signup?next=%2Fposts%2Fp1%23comments"]}><App /></MemoryRouter>);

    fireEvent.change(await screen.findByLabelText("이메일"), { target: { value: "new@example.com" } });
    fireEvent.change(screen.getByLabelText("닉네임"), { target: { value: "초코네" } });
    fireEvent.change(screen.getByLabelText("비밀번호"), { target: { value: "Harbor-lamp-27" } });
    fireEvent.change(screen.getByLabelText("비밀번호 확인"), { target: { value: "Harbor-lamp-27" } });
    const submit = screen.getByRole("button", { name: "가입하고 인증 메일 받기" });
    fireEvent.click(submit);
    expect(screen.getByRole("alert")).toHaveTextContent("동의해 주세요");
    expect(bodies).toHaveLength(0);

    fireEvent.click(screen.getByRole("checkbox"));
    fireEvent.click(submit);
    expect(await screen.findByText(/이미 쓰고 있는 닉네임/)).toBeInTheDocument();

    refusal = "POLICY_CHANGED";
    version = 2;
    fireEvent.click(submit);
    expect(await screen.findByText(/새 내용을 확인하고 다시 동의해/)).toBeInTheDocument();
    expect(screen.getByRole("checkbox")).not.toBeChecked();

    refusal = null;
    fireEvent.click(screen.getByRole("checkbox"));
    fireEvent.click(submit);
    expect(await screen.findByRole("heading", { name: "인증 메일을 확인해 주세요" })).toBeInTheDocument();
    expect(takeNext()).toBe("/posts/p1#comments");
    expect(bodies[2]).toEqual({ email: "new@example.com", password: "Harbor-lamp-27", nickname: "초코네", agreed: true, termsVersion: 2, privacyVersion: 2 });
  });

  it("does not redirect a successful login back to the credentials route", async () => {
    const member = {
      id: "00000000-0000-4000-8000-000000000201",
      nickname: "demo-member-1",
      role: "MEMBER",
      bio: null,
      neighborhoodId: null,
      pets: [],
      showPublicPosts: true,
      showPublicComments: true,
      showPublicPets: true,
      showPublicReactions: true,
    };
    const fetchMock = vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/auth/sessions") && init?.method === "POST") {
        return Promise.resolve(response({ memberId: member.id, expiresAt: "2026-08-13T00:00:00Z", role: "MEMBER" }));
      }
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(response(member));
      return Promise.resolve(response({ items: [], page: { nextCursor: null, hasNext: false } }));
    });
    vi.stubGlobal("fetch", fetchMock);
    document.cookie = "XSRF-TOKEN=test-token; path=/";

    render(
      <MemoryRouter initialEntries={["/login?next=/profile"]}>
        <App />
      </MemoryRouter>,
    );

    fireEvent.change(screen.getByLabelText("이메일"), { target: { value: "demo-member-1@townpet.local" } });
    fireEvent.change(screen.getByLabelText("비밀번호"), { target: { value: "townpet-demo-123!" } });
    fireEvent.click(screen.getByRole("button", { name: "이메일로 로그인" }));

    expect(await screen.findByRole("heading", { name: "demo-member-1님의 프로필" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "내가 쓴 글" })).toHaveAttribute("href", "/my-posts");
    expect(screen.queryByRole("heading", { name: "로그인" })).not.toBeInTheDocument();
  });

  it("says that the email is not verified yet and offers the mail again", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => Promise.resolve(
      String(input).endsWith("/api/v1/auth/sessions") ? response({ code: "EMAIL_NOT_VERIFIED" }, 401) : response({ token: "csrf-token" }))));
    document.cookie = "XSRF-TOKEN=test-token; path=/";
    render(<MemoryRouter initialEntries={["/login"]}><App /></MemoryRouter>);

    fireEvent.change(await screen.findByLabelText("이메일"), { target: { value: "new@example.com" } });
    fireEvent.change(screen.getByLabelText("비밀번호"), { target: { value: "Harbor-lamp-27" } });
    fireEvent.click(screen.getByRole("button", { name: "이메일로 로그인" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("아직 이메일을 인증하지 않았습니다");
    expect(screen.getByRole("link", { name: "인증 메일 다시 받기" })).toHaveAttribute("href", "/verify-email?email=new%40example.com");
  });

  it("opens the first page after signing out and carries the typed email to the reset form", async () => {
    let signedIn = true;
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input, init) => {
      const path = String(input);
      if (path.endsWith("/api/v1/auth/sessions/current") && init?.method === "DELETE") { signedIn = false; return Promise.resolve(response(undefined, 204)); }
      if (path.endsWith("/api/v1/members/me")) return Promise.resolve(signedIn ? response({ id: "m1", nickname: "초코네", role: "MEMBER", pets: [] }) : response({}, 401));
      return Promise.resolve(response({ items: [], page: { nextCursor: null, hasNext: false } }));
    }));
    document.cookie = "XSRF-TOKEN=test-token; path=/";
    function Path() { return <output data-testid="path">{useLocation().pathname}</output>; }
    const { unmount } = render(<MemoryRouter initialEntries={["/profile"]}><App /><Path /></MemoryRouter>);
    fireEvent.click((await screen.findAllByRole("button", { name: "로그아웃" }))[0]);
    await waitFor(() => expect(screen.getByTestId("path")).toHaveTextContent(/^\/$/));
    unmount();

    render(<MemoryRouter initialEntries={["/login"]}><App /></MemoryRouter>);
    fireEvent.change(await screen.findByLabelText("이메일"), { target: { value: "new@example.com" } });
    fireEvent.click(screen.getByRole("link", { name: "비밀번호 재설정" }));
    expect(await screen.findByRole("heading", { name: "비밀번호 재설정" })).toBeInTheDocument();
    expect(screen.getByLabelText("이메일")).toHaveValue("new@example.com");
  });

  it("keeps the password reset request response account-neutral", async () => {
    const fetchMock = vi
      .fn<typeof fetch>()
      .mockResolvedValueOnce(response({ token: "csrf-token" }))
      .mockResolvedValueOnce(response(undefined, 202));
    vi.stubGlobal("fetch", fetchMock);

    render(
      <MemoryRouter initialEntries={["/password/reset"]}>
        <App />
      </MemoryRouter>,
    );

    fireEvent.change(await screen.findByLabelText("이메일"), {
      target: { value: "unknown@example.com" },
    });
    fireEvent.click(screen.getByRole("button", { name: "재설정 메일 요청" }));

    expect(
      await screen.findByText(/계정이 있으면 재설정 메일을 보냅니다/),
    ).toBeInTheDocument();
    expect(fetchMock).toHaveBeenLastCalledWith(
      "/api/v1/auth/password-resets",
      expect.objectContaining({
        method: "POST",
        headers: expect.objectContaining({
          "content-type": "application/json",
          "X-XSRF-TOKEN": "csrf-token",
        }),
      }),
    );

    fetchMock.mockImplementation((input) => Promise.resolve(String(input).endsWith("/csrf")
      ? response({ token: "csrf-token" })
      : response({ status: 429, code: "ACCOUNT_MAIL_LIMIT" }, 429)));
    fireEvent.click(screen.getByRole("button", { name: "재설정 메일 요청" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("메일을 더 보내지 않았습니다");
  });

  it("tells an expired reset link from a password that breaks the rules", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => Promise.resolve(
      String(input).endsWith("/confirmations") ? response({ code: "ACCOUNT_LINK_EXPIRED" }, 400) : response({ token: "csrf-token" }),
    )));
    render(<MemoryRouter initialEntries={["/password/reset?token=abc"]}><App /></MemoryRouter>);

    const submit = async (password: string) => {
      fireEvent.change(await screen.findByLabelText("새 비밀번호"), { target: { value: password } });
      fireEvent.change(screen.getByLabelText("새 비밀번호 확인"), { target: { value: password } });
      fireEvent.click(screen.getByRole("button", { name: "재설정하고 로그인" }));
    };
    await submit("simplepassword");
    expect(await screen.findByRole("alert")).toHaveTextContent("비밀번호 조건");
    await submit("Fresh-pass-2026!");
    expect(await screen.findByText(/링크가 만료되었거나/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "재설정 메일 요청" })).toBeInTheDocument();
  });

  it("signs in with the new password of a reset", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => Promise.resolve(
      String(input).endsWith("/confirmations") ? response({ signedIn: true }) : response({ token: "csrf-token" }),
    )));
    render(<MemoryRouter initialEntries={["/password/reset?token=abc"]}><PasswordResetPage /><Where /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText("새 비밀번호"), { target: { value: "Fresh-pass-2026!" } });
    fireEvent.change(screen.getByLabelText("새 비밀번호 확인"), { target: { value: "Fresh-pass-2026!" } });
    fireEvent.click(screen.getByRole("button", { name: "재설정하고 로그인" }));
    expect(await screen.findByText("at /profile")).toBeInTheDocument();
  });

  it("goes back to the page where the visitor pressed sign in or sign up", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => Promise.resolve(
      String(input).endsWith("/confirmations") ? response({ signedIn: true }) : response({}, 401),
    )));
    const { unmount } = render(<MemoryRouter initialEntries={["/login?next=%2Fposts%2Fp1"]}><App /></MemoryRouter>);
    expect(await screen.findByRole("link", { name: "회원가입" })).toHaveAttribute("href", "/signup?next=%2Fposts%2Fp1");
    unmount();

    rememberNext("/posts/p1");
    document.cookie = "XSRF-TOKEN=test-token; path=/";
    render(<MemoryRouter initialEntries={["/verify-email?token=abc"]}><VerifyEmailPage /><Where /></MemoryRouter>);
    expect(await screen.findByText("at /posts/p1")).toBeInTheDocument();
    rememberNext("//other.example");
    expect(takeNext()).toBeNull();
  });

  it("signs in with the link alone in the browser that signed up", async () => {
    const fetchMock = vi.fn<typeof fetch>((input) => Promise.resolve(
      String(input).endsWith("/confirmations") ? response({ signedIn: true }) : response({ token: "csrf-token" }),
    ));
    vi.stubGlobal("fetch", fetchMock);
    render(<StrictMode><MemoryRouter initialEntries={["/verify-email?token=abc"]}><VerifyEmailPage /><Where /></MemoryRouter></StrictMode>);

    expect(await screen.findByText("at /profile")).toBeInTheDocument();
    const confirmations = fetchMock.mock.calls.filter(([input]) => String(input).endsWith("/confirmations"));
    expect(confirmations).toHaveLength(1);
    expect(confirmations[0][1]).toEqual(expect.objectContaining({ body: JSON.stringify({ token: "abc" }) }));
  });

  it("asks for the password in another browser and keeps the link after a wrong one", async () => {
    const answers = [response({ code: "PASSWORD_REQUIRED" }, 400), response({ code: "PASSWORD_MISMATCH" }, 400), response({ signedIn: true })];
    const fetchMock = vi.fn<typeof fetch>((input) => Promise.resolve(
      String(input).endsWith("/confirmations") ? answers.shift()! : response({ token: "csrf-token" }),
    ));
    vi.stubGlobal("fetch", fetchMock);
    render(<MemoryRouter initialEntries={["/verify-email?token=abc"]}><VerifyEmailPage /><Where /></MemoryRouter>);

    fireEvent.change(await screen.findByLabelText("비밀번호"), { target: { value: "wrong-one" } });
    fireEvent.click(screen.getByRole("button", { name: "인증하고 로그인" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("비밀번호가 맞지 않습니다");
    fireEvent.change(screen.getByLabelText("비밀번호"), { target: { value: "Right-one-27" } });
    fireEvent.click(screen.getByRole("button", { name: "인증하고 로그인" }));
    expect(await screen.findByText("at /profile")).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      "/api/v1/auth/email-verifications/confirmations",
      expect.objectContaining({ body: JSON.stringify({ token: "abc", password: "Right-one-27" }) }),
    );
  });

  it("says why nobody can sign up while a moderator has stopped it", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>((input) => Promise.resolve(String(input).endsWith("/api/v1/posting-rules")
      ? new Response(JSON.stringify({ posts: true, comments: true, memberWriting: true, signUp: false }), { headers: { "content-type": "application/json" } })
      : new Response("{}", { status: 401, headers: { "content-type": "application/json" } }))));
    render(<MemoryRouter initialEntries={["/signup"]}><App /></MemoryRouter>);
    expect(await screen.findByText(/새 회원을 받지 않습니다/)).toBeInTheDocument();
    expect(screen.queryByLabelText("닉네임")).not.toBeInTheDocument();
  });
});
