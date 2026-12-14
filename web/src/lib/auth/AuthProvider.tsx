"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { api, bearer, type ApiProblem, type AuthResponse, type UserView } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

type SignupRequest = components["schemas"]["SignupRequest"];
type LoginRequest = components["schemas"]["LoginRequest"];
type Result = { ok: true } | { ok: false; problem: ApiProblem };

interface Auth {
  status: "loading" | "signedIn" | "signedOut";
  user: UserView | null;
  accessToken: string | null;
  signup: (body: SignupRequest) => Promise<Result>;
  login: (body: LoginRequest) => Promise<Result>;
  /** Ends the session, then loads `redirectTo` fresh so no signed-in state survives in memory. */
  logout: (redirectTo: string) => Promise<void>;
  reloadUser: () => Promise<void>;
  resendVerification: () => Promise<Result>;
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

export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<Auth["status"]>("loading");
  const [user, setUser] = useState<UserView | null>(null);
  const [accessToken, setAccessToken] = useState<string | null>(null);
  // Bumped on every new session so the renewal timer below restarts.
  const [session, setSession] = useState<{ renewInMs: number } | null>(null);

  const apply = useCallback((next: AuthResponse | null) => {
    if (!next?.accessToken) {
      setAccessToken(null);
      setUser(null);
      setStatus("signedOut");
      setSession(null);
      return;
    }
    setAccessToken(next.accessToken);
    setUser(next.user ?? null);
    setStatus("signedIn");
    // Renew a minute before the access token expires.
    setSession({ renewInMs: Math.max(((next.expiresIn ?? 900) - 60) * 1000, 10_000) });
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
      signup: (body) => signIn(api.POST("/api/v1/auth/signup", { body })),
      login: (body) => signIn(api.POST("/api/v1/auth/login", { body })),
      logout: async (redirectTo) => {
        await api.POST("/api/v1/auth/logout");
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
    };
  }, [status, user, accessToken, apply]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): Auth {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth must be used inside AuthProvider");
  return ctx;
}
