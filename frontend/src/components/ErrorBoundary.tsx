import { Component, ErrorInfo, ReactNode } from "react";
import { Link } from "react-router-dom";
import { clientErrorApi } from "../api/client";
import PageState from "./PageState";

type Props = { children: ReactNode; resetKey?: string };
type State = { error: unknown; resetKey?: string };

const RELOADED_AT = "townpet:page-reloaded-at";
const MISSING_FILE = /dynamically imported module|importing a module script failed|unable to preload css/i;

/** After a deployment an open window still asks for the old files. Reloading gets the new ones, but only once a minute, so that a file that is really missing does not reload forever. */
function reloadForNewVersion(error: unknown) {
  if (!(error instanceof Error) || !MISSING_FILE.test(error.message) || !navigator.onLine) return;
  try {
    const last = Number(sessionStorage.getItem(RELOADED_AT));
    if (Date.now() - last < 60_000) return;
    sessionStorage.setItem(RELOADED_AT, String(Date.now()));
  } catch {
    return;
  }
  window.location.reload();
}

export default class ErrorBoundary extends Component<Props, State> {
  state: State = { error: null };

  /** Another page starts clean. */
  static getDerivedStateFromProps({ resetKey }: Props, state: State): Partial<State> | null {
    return resetKey === state.resetKey ? null : { error: null, resetKey };
  }

  static getDerivedStateFromError(error: unknown): Partial<State> {
    return { error };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error("Unhandled render error", { message: error.message, componentStack: info.componentStack });
    if (MISSING_FILE.test(error?.message)) reloadForNewVersion(error);
    else if (error instanceof Error) clientErrorApi.report(error);
  }

  render() {
    if (!this.state.error) return this.props.children;
    return (
      <PageState title="화면을 표시하는 중 문제가 발생했습니다" message="새로고침해도 같으면 잠시 후 다시 들어와 주세요.">
        <button className="button button-soft" type="button" onClick={() => window.location.reload()}>새로고침</button>
        <Link className="button button-primary" to="/">홈으로</Link>
      </PageState>
    );
  }
}
