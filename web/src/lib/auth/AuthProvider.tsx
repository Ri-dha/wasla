"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { api, bearer, formBody, jsonPart, setAccessTokenSource, type ApiProblem, type AuthResponse, type UserView } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import { getDataSource, isDataError, isDemoMode, resetDemo, type DemoPersona, type User } from "@/lib/data";

type SignupRequest = components["schemas"]["SignupRequest"];
type LoginRequest = components["schemas"]["LoginRequest"];
type Result = { ok: true } | { ok: false; problem: ApiProblem };

export type AuthUser = UserView;

interface Auth {
  status: "loading" | "signedIn" | "signedOut";
  user: AuthUser | null;
  accessToken: string | null;
  /** `document` is the trade licence (brand) or ID (creator); the API refuses a sign-up without one. */
  signup: (body: SignupRequest, document: File | null) => Promise<Result>;
  login: (body: LoginRequest) => Promise<Result>;
  /** Ends the session, then loads `redirectTo` fresh so no signed-in state survives in memory. */
  logout: (redirectTo: string) => Promise<void>;
  reloadUser: () => Promise<void>;
  resendVerification: () => Promise<Result>;
  /** Only in demo mode (NEXT_PUBLIC_WASLA_DEMO=true); null when the site talks to the API. */
  demo: DemoAuth | null;
}

export interface DemoAuth {
  /** The ready-made accounts for one-click sign-in. */
  personas: DemoPersona[];
  /** Signs in a persona by its id ("sara", "ali", "admin", "rawan", "hiba"). */
  signInAs: (personaId: string) => Promise<Result>;
  /** Stands in for opening the emailed link: marks the signed-in user's email verified. */
  verifyEmail: () => Promise<Result>;
  /** Puts the demo data back to its starting state and signs out. */
  reset: () => Promise<void>;
}

const AuthContext = createContext<Auth | null>(null);

/**
 * Refresh tokens are single use, so two refreshes racing with the same cookie would look like a
 * stolen token and sign the user out everywhere. Serialise them: across tabs with the Web Locks
 * API, and within a tab by sharing the in-flight request (React runs effects twice in dev).
 */
let inFlightRefresh: Promise<AuthResponse | null> | null = null;

function refreshSession(): Promise<AuthResponse | null> {
  if (!inFlightRefresh) {
    const run = async () => {
      const { data } = await api.POST("/api/v1/auth/refresh");
      return data ?? null;
    };
    const locked =
      typeof navigator !== "undefined" && "locks" in navigator
        ? (navigator.locks.request("wasla-refresh", run) as Promise<AuthResponse | null>)
        : run();
    inFlightRefresh = locked.finally(() => {
      inFlightRefresh = null;
    });
  }
  return inFlightRefresh;
}

/** Demo mode is fixed at build time, so one of the two providers is used for the whole session. */
export function AuthProvider({ children }: { children: ReactNode }) {
  return isDemoMode ? <DemoAuthProvider>{children}</DemoAuthProvider> : <ApiAuthProvider>{children}</ApiAuthProvider>;
}

function ApiAuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<Auth["status"]>("loading");
  const [user, setUser] = useState<UserView | null>(null);
  const [accessToken, setAccessToken] = useState<string | null>(null);
  // Bumped on every new session so the renewal timer below restarts.
  const [session, setSession] = useState<{ renewInMs: number } | null>(null);

  const apply = useCallback((next: AuthResponse | null) => {
    const token = next?.accessToken ?? null;
    setAccessTokenSource(token ? () => token : null);
    if (!token) {
      setAccessToken(null);
      setUser(null);
      setStatus("signedOut");
      setSession(null);
      return;
    }
    setAccessToken(token);
    setUser(next?.user ?? null);
    setStatus("signedIn");
    // Renew a minute before the access token expires.
    setSession({ renewInMs: Math.max(((next?.expiresIn ?? 900) - 60) * 1000, 10_000) });
  }, []);

  useEffect(() => {
    void refreshSession().then(apply);
  }, [apply]);

  useEffect(() => {
    if (!session) return;
    const timer = setTimeout(() => void refreshSession().then(apply), session.renewInMs);
    return () => clearTimeout(timer);
  }, [session, apply]);

  const value = useMemo<Auth>(() => {
    const signIn = async (call: Promise<{ data?: AuthResponse; error?: unknown }>): Promise<Result> => {
      const { data, error } = await call;
      if (data) {
        apply(data);
        return { ok: true };
      }
      return { ok: false, problem: (error ?? {}) as ApiProblem };
    };
    return {
      status,
      user,
      accessToken,
      signup: (body, document) =>
        signIn(api.POST("/api/v1/auth/signup", { body: formBody({ account: jsonPart(body), ...(document ? { document } : {}) }) })),
      login: (body) => signIn(api.POST("/api/v1/auth/login", { body })),
      logout: async (redirectTo) => {
        await api.POST("/api/v1/auth/logout");
        setAccessTokenSource(null);
        window.location.replace(redirectTo);
      },
      reloadUser: async () => {
        const { data } = await api.GET("/api/v1/me", { headers: bearer(accessToken) });
        if (data) setUser(data);
      },
      resendVerification: async () => {
        const { error } = await api.POST("/api/v1/auth/resend-verification", { headers: bearer(accessToken) });
        return error ? { ok: false, problem: error as ApiProblem } : { ok: true };
      },
      demo: null,
    };
  }, [status, user, accessToken, apply]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

/** The demo data layer's error codes, as the codes the pages already translate (errors.* in the dictionaries). */
const demoProblemCodes: Record<string, string> = {
  wrong_credentials: "invalid_credentials",
  email_taken: "email_taken",
  account_suspended: "account_suspended",
  validation: "validation_failed",
  not_allowed: "role_not_allowed",
  not_signed_in: "invalid_session",
};

function demoProblem(reason: unknown): ApiProblem {
  if (!isDataError(reason)) return { code: "generic" };
  const field = reason.details.field;
  return {
    code: demoProblemCodes[reason.code] ?? "generic",
    ...(typeof field === "string" ? { fields: { [field]: reason.code } } : {}),
  };
}

function toUserView(user: User): AuthUser {
  return {
    id: user.id,
    email: user.email,
    displayName: user.displayName,
    role: user.role,
    locale: user.locale,
    emailVerified: user.emailVerified,
    reviewStatus: user.reviewStatus,
  };
}

/** There is no token in the demo; pages that pass one to the API only do so outside demo mode. */
const DEMO_TOKEN = "demo";

/**
 * Same `useAuth()` shape with no API behind it: the session lives in the demo store (kept in
 * sessionStorage, so a reload stays signed in), any password works, and sign-up makes an
 * in-memory account that is unverified and in review.
 */
function DemoAuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<Auth["status"]>("loading");
  const [user, setUser] = useState<AuthUser | null>(null);
  const [personas, setPersonas] = useState<DemoPersona[]>([]);

  const apply = useCallback((next: User | null) => {
    setUser(next ? toUserView(next) : null);
    setStatus(next ? "signedIn" : "signedOut");
  }, []);

  useEffect(() => {
    const source = getDataSource();
    void source.session.listDemoPersonas().then(setPersonas);
    void source.session.currentUser().then(apply, () => apply(null));
  }, [apply]);

  const value = useMemo<Auth>(() => {
    const source = getDataSource();
    const signIn = async (call: () => Promise<User>): Promise<Result> => {
      try {
        apply(await call());
        return { ok: true };
      } catch (reason) {
        return { ok: false, problem: demoProblem(reason) };
      }
    };
    return {
      status,
      user,
      accessToken: user ? DEMO_TOKEN : null,
      signup: (body, document) =>
        signIn(async () => {
          // A file that cannot be stored leaves the account with the demo's sample document.
          const stored = document ? await source.files.upload(document, document.name, "ACCOUNT_DOCUMENT").catch(() => null) : null;
          return source.session.signUp({ email: body.email, password: body.password, role: body.role, displayName: body.displayName, locale: body.locale, document: stored });
        }),
      login: (body) => signIn(() => source.session.signInWithEmail(body.email)),
      logout: async (redirectTo) => {
        await source.session.signOut();
        window.location.replace(redirectTo);
      },
      reloadUser: async () => {
        const current = await source.session.currentUser();
        if (current) setUser(toUserView(current));
      },
      resendVerification: async () => {
        try {
          const current = await source.session.currentUser();
          // Same answer the API gives, so the verify page moves on once the email is confirmed.
          if (current?.emailVerified) return { ok: false, problem: { code: "already_verified" } };
          await source.session.resendVerification();
          return { ok: true };
        } catch (reason) {
          return { ok: false, problem: demoProblem(reason) };
        }
      },
      demo: {
        personas,
        signInAs: (personaId) => signIn(() => source.session.signInAs(personaId)),
        verifyEmail: () => signIn(() => source.session.verifyEmail()),
        reset: async () => {
          resetDemo();
          apply(null);
        },
      },
    };
  }, [status, user, personas, apply]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): Auth {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth must be used inside AuthProvider");
  return ctx;
}
