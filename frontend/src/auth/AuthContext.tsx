import { createContext, ReactNode, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { ApiError, authApi, memberApi, type Member } from "../api/client";

export type AuthStatus = "loading" | "authenticated" | "anonymous" | "error";

type AuthContextValue = {
  status: AuthStatus;
  member: Member | null;
  refresh: () => void;
  updateMember: (member: Member) => void;
  signOut: () => Promise<void>;
};

const AuthContext = createContext<AuthContextValue | null>(null);

function isCredentialsRoute(pathname: string) {
  return ["/login", "/signup", "/password", "/verify-email"].some(
    (path) => pathname === path || pathname.startsWith(`${path}/`),
  );
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const { pathname, key } = useLocation();
  const navigate = useNavigate();
  const leaving = useRef(false);
  const [state, setState] = useState<{ status: AuthStatus; member: Member | null }>({
    status: "loading",
    member: null,
  });
  const controllerRef = useRef<AbortController | null>(null);

  const loadMember = useCallback(() => {
    controllerRef.current?.abort();
    const controller = new AbortController();
    controllerRef.current = controller;
    setState({ status: "loading", member: null });
    memberApi.current(controller.signal)
      .then((member) => {
        if (controllerRef.current === controller) setState({ status: "authenticated", member });
      })
      .catch((requestError: unknown) => {
        if (requestError instanceof DOMException && requestError.name === "AbortError") return;
        if (controllerRef.current !== controller) return;
        if (requestError instanceof ApiError && requestError.status === 401) {
          setState({ status: "anonymous", member: null });
          return;
        }
        setState({ status: "error", member: null });
      });
  }, []);

  // Publishes a saved member without the "loading" state of a reload, which would unmount the page.
  const updateMember = useCallback((member: Member) => {
    setState((current) => current.member?.id === member.id ? { ...current, member } : current);
  }, []);

  const credentialsRoute = isCredentialsRoute(pathname);
  useEffect(() => {
    if (credentialsRoute) {
      controllerRef.current?.abort();
      // Keep the transition unresolved until the next protected route can
      // load the session. Setting `anonymous` here races with login's
      // navigate() and can immediately redirect a successful login back to
      // the credentials page.
      setState({ status: "loading", member: null });
      return;
    }
    loadMember();
  }, [credentialsRoute, loadMember]);

  // Leaves first and forgets the member after: a page that needs one would send the visitor to sign in again.
  const signOut = useCallback(async () => {
    leaving.current = true;
    try { await authApi.logout(); } catch (error) { leaving.current = false; throw error; }
    navigate("/");
  }, [navigate]);

  useEffect(() => {
    if (!leaving.current) return;
    leaving.current = false;
    loadMember();
  }, [key, loadMember]);

  useEffect(() => {
    const handleAuthChange = () => {
      if (!credentialsRoute && !leaving.current) loadMember();
    };
    window.addEventListener("townpet:auth-change", handleAuthChange);
    return () => window.removeEventListener("townpet:auth-change", handleAuthChange);
  }, [credentialsRoute, loadMember]);

  useEffect(() => () => controllerRef.current?.abort(), []);

  const value = useMemo(() => ({ ...state, refresh: loadMember, updateMember, signOut }), [loadMember, signOut, state, updateMember]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const value = useContext(AuthContext);
  if (!value) throw new Error("useAuth must be used inside AuthProvider");
  return value;
}
