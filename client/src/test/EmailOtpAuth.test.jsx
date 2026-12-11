import React from "react";

import {
  afterEach,
  beforeEach,
  describe,
  expect,
  it,
  vi,
} from "vitest";

import {
  act,
  fireEvent,
  render,
  renderHook,
  screen,
  waitFor,
} from "@testing-library/react";

import userEvent from "@testing-library/user-event";

import {
  MemoryRouter,
  Route,
  Routes,
} from "react-router-dom";

import { AuthProvider } from "../context/AuthContext";
import { QueryClientProvider } from "@tanstack/react-query";
import { QueryClient } from "@tanstack/react-query";
import Signup from "../pages/Signup";
import ForgotPassword from "../pages/ForgotPassword";
import Login from "../pages/Login";
import OAuth2Success from "../pages/OAuth2Success";
import useResendCooldown from "../lib/useResendCooldown";

vi.mock("../lib/api", async () => {
  const actual = await vi.importActual("../lib/api");

  return {
    ...actual,
    apiFetch: vi.fn(),
  };
});

import { apiFetch } from "../lib/api";

const GENERIC_RESET_MESSAGE =
  "If an account exists for that email, a verification code has been sent.";

const CHALLENGE = {
  message: "Verification code sent",
  email: "user@example.com",
  challengeId: "challenge-1",
  expiresInSeconds: 300,
  resendAfterSeconds: 60,
};

const SESSION = {
  token: "jwt-session-token",
  id: 7,
  name: "Test User",
  email: "user@example.com",
  role: "USER",
};

const QUERY_CLIENT = {
  defaultOptions: { queries: { retry: false } },
};

function renderSignup() {
  return render(
    <QueryClientProvider client={new QueryClient(QUERY_CLIENT)}>
      <AuthProvider>
        <MemoryRouter initialEntries={["/signup"]}>
          <Routes>
            <Route path="/signup" element={<Signup />} />
            <Route path="/" element={<div>Home destination</div>} />
            <Route
              path="/login"
              element={<div>Login destination</div>}
            />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>
  );
}

function renderForgotPassword() {
  return render(
    <QueryClientProvider client={new QueryClient(QUERY_CLIENT)}>
      <AuthProvider>
        <MemoryRouter initialEntries={["/forgot-password"]}>
          <Routes>
            <Route
              path="/forgot-password"
              element={<ForgotPassword />}
            />
            <Route
              path="/login"
              element={<div>Login destination</div>}
            />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>
  );
}

function renderLogin() {
  return render(
    <QueryClientProvider client={new QueryClient(QUERY_CLIENT)}>
      <AuthProvider>
        <MemoryRouter initialEntries={["/login"]}>
          <Routes>
            <Route path="/login" element={<Login />} />
            <Route path="/" element={<div>Home destination</div>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>
  );
}

function fillSignupFields() {
  fireEvent.change(screen.getByLabelText("Full name"), {
    target: { value: "Test User" },
  });

  fireEvent.change(screen.getByLabelText("Email"), {
    target: { value: "User@Example.com" },
  });

  fireEvent.change(screen.getByLabelText("Password"), {
    target: { value: "secret123" },
  });
}

async function enterOtp(user, code = "123456") {
  for (let index = 0; index < code.length; index += 1) {
    await user.type(
      screen.getByLabelText(`Digit ${index + 1} of 6`),
      code[index]
    );
  }
}

async function startSignup(user, challenge = CHALLENGE) {
  apiFetch.mockResolvedValueOnce(challenge);

  renderSignup();

  await user.type(
    screen.getByLabelText("Full name"),
    "Test User"
  );
  await user.type(
    screen.getByLabelText("Email"),
    "User@Example.com"
  );
  await user.type(
    screen.getByLabelText("Password"),
    "secret123"
  );
  await user.click(
    screen.getByRole("button", { name: /create account/i })
  );

  await screen.findByTestId("signup-otp-step");
}

async function startRecovery(user) {
  apiFetch.mockResolvedValueOnce({
    message: GENERIC_RESET_MESSAGE,
  });

  renderForgotPassword();

  await user.type(
    screen.getByLabelText("Email address"),
    "User@Example.com"
  );
  await user.click(
    screen.getByRole("button", {
      name: /send verification code/i,
    })
  );

  await screen.findByTestId("reset-otp-step");
}

beforeEach(() => {
  localStorage.clear();
  apiFetch.mockReset();
});

afterEach(() => {
  vi.useRealTimers();
  localStorage.clear();
});

describe("registration email OTP", () => {
  it("starts registration with the exact challenge contract and no session", async () => {
    const user = userEvent.setup();

    await startSignup(user);

    expect(
      screen.getByTestId("signup-otp-step")
    ).toBeInTheDocument();
    expect(
      screen.getByTestId("signup-verification-email")
    ).toHaveTextContent("user@example.com");

    expect(localStorage.getItem("cinepassToken")).toBeNull();
    expect(localStorage.getItem("cinepassUser")).toBeNull();
    expect(localStorage.length).toBe(0);

    expect(apiFetch).toHaveBeenCalledTimes(1);

    const [path, options] = apiFetch.mock.calls[0];

    expect(path).toBe("/api/auth/signup");
    expect(JSON.parse(options.body)).toEqual({
      name: "Test User",
      email: "user@example.com",
      password: "secret123",
      role: "USER",
    });
  });

  it("keeps the existing theatre-owner signup role", async () => {
    const user = userEvent.setup();

    apiFetch.mockResolvedValueOnce({
      ...CHALLENGE,
      email: "owner@example.com",
    });

    renderSignup();

    await user.click(
      screen.getByRole("button", { name: /theatre owner/i })
    );
    await user.type(
      screen.getByLabelText("Full name"),
      "Owner User"
    );
    await user.type(
      screen.getByLabelText("Email"),
      "Owner@Example.com"
    );
    await user.type(
      screen.getByLabelText("Password"),
      "secret123"
    );
    await user.click(
      screen.getByRole("button", { name: /create account/i })
    );

    await screen.findByTestId("signup-otp-step");

    const [path, options] = apiFetch.mock.calls[0];

    expect(path).toBe("/api/auth/signup");
    expect(JSON.parse(options.body)).toEqual({
      name: "Owner User",
      email: "owner@example.com",
      password: "secret123",
      role: "THEATRE_OWNER",
    });
  });

  it("verifies the code, stores the existing session keys and redirects home", async () => {
    const user = userEvent.setup();

    await startSignup(user);

    await enterOtp(user, "123456");

    apiFetch.mockResolvedValueOnce(SESSION);

    await user.click(
      screen.getByRole("button", { name: /verify email/i })
    );

    expect(
      await screen.findByText("Home destination")
    ).toBeInTheDocument();

    expect(apiFetch).toHaveBeenCalledTimes(2);

    const [path, options] = apiFetch.mock.calls[1];

    expect(path).toBe("/api/auth/signup/verify");
    expect(JSON.parse(options.body)).toEqual({
      email: "user@example.com",
      otp: "123456",
      challengeId: "challenge-1",
    });

    expect(localStorage.getItem("cinepassToken")).toBe(
      SESSION.token
    );
    expect(
      JSON.parse(localStorage.getItem("cinepassUser"))
    ).toEqual({
      id: 7,
      name: "Test User",
      email: "user@example.com",
      role: "USER",
    });
    expect(localStorage.length).toBe(2);
  });

  it("surfaces the backend's generic error for invalid, expired or locked codes", async () => {
    const user = userEvent.setup();

    await startSignup(user);
    await enterOtp(user);

    apiFetch.mockRejectedValueOnce(
      Object.assign(
        new Error("Invalid or expired verification code"),
        { status: 400 }
      )
    );

    await user.click(
      screen.getByRole("button", { name: /verify email/i })
    );

    const alert = await screen.findByRole("alert");

    expect(alert).toHaveTextContent(
      "Invalid or expired verification code"
    );
    expect(alert).toHaveTextContent(
      /request a new code below/i
    );
    expect(localStorage.getItem("cinepassToken")).toBeNull();
    expect(
      screen.getByLabelText("Digit 1 of 6")
    ).toHaveValue("");
  });

  it("prevents duplicate registration submissions while the request is pending", async () => {
    let resolveChallenge;
    const pending = new Promise((resolve) => {
      resolveChallenge = resolve;
    });

    apiFetch.mockReturnValueOnce(pending);

    renderSignup();
    fillSignupFields();

    const submit = screen.getByRole("button", {
      name: /create account/i,
    });

    fireEvent.click(submit);
    fireEvent.click(submit);

    expect(apiFetch).toHaveBeenCalledTimes(1);

    await act(async () => {
      resolveChallenge(CHALLENGE);
      await Promise.resolve();
    });

    expect(
      screen.getByTestId("signup-otp-step")
    ).toBeInTheDocument();
  });

  it("prevents duplicate verification submissions", async () => {
    const user = userEvent.setup();

    await startSignup(user);
    await enterOtp(user);

    let resolveSession;
    const pending = new Promise((resolve) => {
      resolveSession = resolve;
    });

    apiFetch.mockReturnValueOnce(pending);

    const verify = screen.getByRole("button", {
      name: /verify email/i,
    });

    fireEvent.click(verify);
    fireEvent.click(verify);

    expect(apiFetch).toHaveBeenCalledTimes(2);

    await act(async () => {
      resolveSession(SESSION);
      await Promise.resolve();
    });

    expect(
      await screen.findByText("Home destination")
    ).toBeInTheDocument();
  });

  it("honours the server resend cooldown and calls the signup resend endpoint", async () => {
    const user = userEvent.setup();

    await startSignup(user, {
      ...CHALLENGE,
      resendAfterSeconds: 1,
    });

    expect(
      screen.getByRole("button", { name: /resend in 1s/i })
    ).toBeDisabled();

    await waitFor(
      () =>
        expect(
          screen.getByRole("button", {
            name: /^resend code$/i,
          })
        ).toBeEnabled(),
      { timeout: 3000 }
    );

    apiFetch.mockResolvedValueOnce({
      message:
        "If a pending verification exists, a new code has been sent.",
    });

    await user.click(
      screen.getByRole("button", { name: /^resend code$/i })
    );

    expect(
      await screen.findByRole("status")
    ).toHaveTextContent(
      "If a pending verification exists, a new code has been sent."
    );

    const [path, options] = apiFetch.mock.calls[1];

    expect(path).toBe("/api/auth/signup/resend");
    expect(JSON.parse(options.body)).toEqual({
      email: "user@example.com",
    });
    expect(
      screen.getByRole("button", { name: /resend in 60s/i })
    ).toBeDisabled();
  });

  it("surfaces a signup resend rate limit without leaving the OTP step", async () => {
    const user = userEvent.setup();

    await startSignup(user, {
      ...CHALLENGE,
      resendAfterSeconds: 1,
    });

    await waitFor(
      () =>
        expect(
          screen.getByRole("button", {
            name: /^resend code$/i,
          })
        ).toBeEnabled(),
      { timeout: 3000 }
    );

    apiFetch.mockRejectedValueOnce(
      Object.assign(
        new Error("Too many attempts. Please try again shortly."),
        { status: 429 }
      )
    );

    await user.click(
      screen.getByRole("button", { name: /^resend code$/i })
    );

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Too many attempts. Please try again shortly."
    );
    expect(
      screen.getByTestId("signup-otp-step")
    ).toBeInTheDocument();
    expect(localStorage.getItem("cinepassToken")).toBeNull();
  });
});

describe("forgot-password recovery", () => {
  it("does not reveal whether the recovery email is registered", async () => {
    const user = userEvent.setup();

    await startRecovery(user);

    expect(screen.getByRole("status")).toHaveTextContent(
      GENERIC_RESET_MESSAGE
    );
    expect(
      screen.getByTestId("reset-verification-email")
    ).toHaveTextContent("user@example.com");
    expect(
      screen.queryByText(/not registered|no account|does not exist/i)
    ).not.toBeInTheDocument();
    expect(localStorage.getItem("cinepassToken")).toBeNull();

    const [path, options] = apiFetch.mock.calls[0];

    expect(path).toBe("/api/auth/password-reset/request");
    expect(JSON.parse(options.body)).toEqual({
      email: "user@example.com",
    });
  });

  it("verifies the reset code and redirects to login without authenticating", async () => {
    const user = userEvent.setup();

    await startRecovery(user);
    await enterOtp(user, "654321");

    await user.type(
      screen.getByLabelText("New password"),
      "new-secret-123"
    );
    await user.type(
      screen.getByLabelText("Confirm new password"),
      "new-secret-123"
    );

    apiFetch.mockResolvedValueOnce({
      message:
        "Password updated. Please sign in with your new password.",
    });

    await user.click(
      screen.getByRole("button", { name: /update password/i })
    );

    expect(
      await screen.findByText("Login destination")
    ).toBeInTheDocument();

    const [path, options] = apiFetch.mock.calls[1];

    expect(path).toBe("/api/auth/password-reset/verify");
    expect(JSON.parse(options.body)).toEqual({
      email: "user@example.com",
      otp: "654321",
      newPassword: "new-secret-123",
    });

    expect(localStorage.getItem("cinepassToken")).toBeNull();
    expect(localStorage.getItem("cinepassUser")).toBeNull();
    expect(localStorage.length).toBe(0);
  });

  it("requires matching password confirmation", async () => {
    const user = userEvent.setup();

    await startRecovery(user);
    await enterOtp(user, "654321");

    await user.type(
      screen.getByLabelText("New password"),
      "new-secret-123"
    );
    await user.type(
      screen.getByLabelText("Confirm new password"),
      "different-123"
    );

    await user.click(
      screen.getByRole("button", { name: /update password/i })
    );

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Passwords do not match"
    );
    expect(apiFetch).toHaveBeenCalledTimes(1);
    expect(
      screen.getByTestId("reset-otp-step")
    ).toBeInTheDocument();
  });

  it("surfaces the backend's generic error for an invalid or expired reset code", async () => {
    const user = userEvent.setup();

    await startRecovery(user);
    await enterOtp(user, "654321");

    await user.type(
      screen.getByLabelText("New password"),
      "new-secret-123"
    );
    await user.type(
      screen.getByLabelText("Confirm new password"),
      "new-secret-123"
    );

    apiFetch.mockRejectedValueOnce(
      Object.assign(
        new Error("Invalid or expired verification code"),
        { status: 400 }
      )
    );

    await user.click(
      screen.getByRole("button", { name: /update password/i })
    );

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Invalid or expired verification code"
    );
    expect(localStorage.getItem("cinepassToken")).toBeNull();
    expect(
      screen.getByTestId("reset-otp-step")
    ).toBeInTheDocument();
    expect(
      screen.getByLabelText("Digit 1 of 6")
    ).toHaveValue("");
  });

  it("resends recovery through the request endpoint after the countdown", async () => {
    vi.useFakeTimers();

    apiFetch.mockResolvedValueOnce({
      message: GENERIC_RESET_MESSAGE,
    });

    renderForgotPassword();

    fireEvent.change(
      screen.getByLabelText("Email address"),
      { target: { value: "User@Example.com" } }
    );
    fireEvent.click(
      screen.getByRole("button", {
        name: /send verification code/i,
      })
    );

    await act(async () => {
      await Promise.resolve();
    });

    expect(
      screen.getByTestId("reset-otp-step")
    ).toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: /resend in 60s/i })
    ).toBeDisabled();

    for (let second = 0; second < 60; second += 1) {
      act(() => {
        vi.advanceTimersByTime(1000);
      });
    }

    expect(
      screen.getByRole("button", { name: /^resend code$/i })
    ).toBeEnabled();

    apiFetch.mockResolvedValueOnce({
      message: GENERIC_RESET_MESSAGE,
    });

    fireEvent.click(
      screen.getByRole("button", { name: /^resend code$/i })
    );

    await act(async () => {
      await Promise.resolve();
    });

    expect(apiFetch).toHaveBeenCalledTimes(2);

    const [path, options] = apiFetch.mock.calls[1];

    expect(path).toBe("/api/auth/password-reset/request");
    expect(JSON.parse(options.body)).toEqual({
      email: "user@example.com",
    });
    expect(screen.getByRole("status")).toHaveTextContent(
      GENERIC_RESET_MESSAGE
    );
  });

  it("surfaces a recovery initiation rate limit", async () => {
    const user = userEvent.setup();

    apiFetch.mockRejectedValueOnce(
      Object.assign(
        new Error("Too many attempts. Please try again shortly."),
        { status: 429 }
      )
    );

    renderForgotPassword();

    await user.type(
      screen.getByLabelText("Email address"),
      "user@example.com"
    );
    await user.click(
      screen.getByRole("button", {
        name: /send verification code/i,
      })
    );

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Too many attempts. Please try again shortly."
    );
    expect(
      screen.queryByTestId("reset-otp-step")
    ).not.toBeInTheDocument();
    expect(localStorage.getItem("cinepassToken")).toBeNull();
  });

  it("prevents duplicate recovery requests", async () => {
    let resolveRequest;
    const pending = new Promise((resolve) => {
      resolveRequest = resolve;
    });

    apiFetch.mockReturnValueOnce(pending);

    renderForgotPassword();

    fireEvent.change(
      screen.getByLabelText("Email address"),
      { target: { value: "user@example.com" } }
    );

    const submit = screen.getByRole("button", {
      name: /send verification code/i,
    });

    fireEvent.click(submit);
    fireEvent.click(submit);

    expect(apiFetch).toHaveBeenCalledTimes(1);

    await act(async () => {
      resolveRequest({ message: GENERIC_RESET_MESSAGE });
      await Promise.resolve();
    });

    expect(
      screen.getByTestId("reset-otp-step")
    ).toBeInTheDocument();
  });
});

describe("authentication regression", () => {
  it("keeps normal login OTP-free and compatible with existing storage", async () => {
    const user = userEvent.setup();

    apiFetch.mockResolvedValueOnce(SESSION);

    renderLogin();

    expect(
      screen.getByRole("link", { name: "Forgot password?" })
    ).toHaveAttribute("href", "/forgot-password");

    await user.type(
      screen.getByLabelText("Email address"),
      "user@example.com"
    );
    await user.type(
      screen.getByLabelText("Password"),
      "secret123"
    );
    await user.click(
      screen.getByRole("button", { name: /sign in to cinepass/i })
    );

    expect(
      await screen.findByText("Home destination")
    ).toBeInTheDocument();

    expect(apiFetch).toHaveBeenCalledTimes(1);
    expect(apiFetch.mock.calls[0][0]).toBe("/api/auth/login");
    expect(
      document.querySelector('[data-testid="otp-input-group"]')
    ).toBeNull();

    expect(localStorage.getItem("cinepassToken")).toBe(
      SESSION.token
    );
    expect(
      JSON.parse(localStorage.getItem("cinepassUser"))
    ).toEqual({
      id: 7,
      name: "Test User",
      email: "user@example.com",
      role: "USER",
    });
  });

  it("keeps the OAuth completion flow unchanged", async () => {
    vi.spyOn(console, "log").mockImplementation(() => {});

    apiFetch.mockResolvedValueOnce({
      id: 11,
      name: "OAuth User",
      email: "oauth@example.com",
      role: "USER",
    });

    render(
      <AuthProvider>
        <MemoryRouter
          initialEntries={["/oauth2/success?token=oauth-token"]}
        >
          <Routes>
            <Route
              path="/oauth2/success"
              element={<OAuth2Success />}
            />
            <Route
              path="/"
              element={<div>Home destination</div>}
            />
            <Route
              path="/login"
              element={<div>Login destination</div>}
            />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    );

    expect(
      await screen.findByText("Home destination")
    ).toBeInTheDocument();

    expect(apiFetch).toHaveBeenCalledTimes(1);
    expect(apiFetch.mock.calls[0][0]).toBe("/api/auth/me");
    expect(localStorage.getItem("cinepassToken")).toBe(
      "oauth-token"
    );
    expect(
      JSON.parse(localStorage.getItem("cinepassUser"))
    ).toEqual({
      id: 11,
      name: "OAuth User",
      email: "oauth@example.com",
      role: "USER",
    });
  });
});

describe("resend cooldown hook", () => {
  it("reaches zero on the real clock without relying on a fixed interval chain", () => {
    vi.useFakeTimers();

    const { result } = renderHook(() => useResendCooldown());

    expect(result.current.secondsLeft).toBe(0);

    act(() => {
      result.current.start(60);
    });

    expect(result.current.secondsLeft).toBe(60);

    for (let second = 0; second < 60; second += 1) {
      act(() => {
        vi.advanceTimersByTime(1000);
      });
    }

    expect(result.current.secondsLeft).toBe(0);
  });
});
