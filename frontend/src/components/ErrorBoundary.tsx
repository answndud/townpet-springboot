import { Component, ErrorInfo, ReactNode } from "react";
import { Link } from "react-router-dom";
import PageState from "./PageState";

type Props = { children: ReactNode };
type State = { error: unknown };

export default class ErrorBoundary extends Component<Props, State> {
  state: State = { error: null };

  static getDerivedStateFromError(error: unknown): State {
    return { error };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error("Unhandled render error", { message: error.message, componentStack: info.componentStack });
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
