import React from "react";

/**
 * Top-level React error boundary preventing unexpected runtime errors from
 * leaving customers on a blank screen. Never displays raw stack traces.
 */
class ErrorBoundary extends React.Component {
  constructor(props) {
    super(props);
    this.state = { hasError: false };
    this.handleRetry = this.handleRetry.bind(this);
    this.handleReload = this.handleReload.bind(this);
  }

  static getDerivedStateFromError() {
    return { hasError: true };
  }

  componentDidCatch(error) {
    // Keep logs minimal and safe for browser console inspection.
    if (typeof console !== "undefined" && console.error) {
      console.error("UI error boundary caught:", error?.message || "Unexpected error");
    }
  }

  handleRetry() {
    this.setState({ hasError: false });
  }

  handleReload() {
    window.location.reload();
  }

  render() {
    if (this.state.hasError) {
      return (
        <div
          role="alert"
          className="min-h-screen flex items-center justify-center px-6 bg-[var(--page)] text-[var(--ink)]"
        >
          <div className="max-w-md w-full rounded-2xl border border-[var(--line)] bg-[var(--surface)] p-8 text-center shadow-lg">
            <h1 className="text-xl font-semibold tracking-tight mb-2">
              Something went wrong
            </h1>
            <p className="text-sm text-[var(--muted)] mb-6">
              An unexpected error interrupted this screen. You can try again or
              reload the page.
            </p>
            <div className="flex items-center justify-center gap-3">
              <button
                type="button"
                onClick={this.handleRetry}
                className="px-4 py-2 rounded-lg text-sm font-medium bg-[var(--accent)] text-white hover:opacity-90 transition cursor-pointer"
              >
                Try again
              </button>
              <button
                type="button"
                onClick={this.handleReload}
                className="px-4 py-2 rounded-lg text-sm font-medium border border-[var(--line)] bg-transparent text-[var(--ink)] hover:opacity-80 transition cursor-pointer"
              >
                Reload page
              </button>
            </div>
          </div>
        </div>
      );
    }

    return this.props.children;
  }
}

export default ErrorBoundary;
