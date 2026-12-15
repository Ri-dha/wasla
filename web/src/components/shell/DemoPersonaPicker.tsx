"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { FormError } from "@/components/FormBits";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { DemoPersona } from "@/lib/data";
import { dashboardFor } from "@/lib/routes";
import { PersonaAvatar, personaHint, roleLabel } from "./PersonaAvatar";

/**
 * One-click sign-in as a ready-made demo account (`useAuth().demo`). The login form renders it
 * under the form, only in demo mode.
 */
export function DemoPersonaPicker() {
  const { t, tError, locale } = useI18n();
  const { demo } = useAuth();
  const router = useRouter();
  const [pendingId, setPendingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  if (!demo || demo.personas.length === 0) return null;

  async function signIn(persona: DemoPersona) {
    if (!demo) return;
    setPendingId(persona.id);
    setError(null);
    const result = await demo.signInAs(persona.id);
    if (result.ok) {
      router.push(dashboardFor(persona.role, locale));
      // The login page's state is kept for the way back: do not leave the buttons disabled.
      setPendingId(null);
    } else {
      setPendingId(null);
      setError(tError(result.problem.code));
    }
  }

  return (
    <Card padded={false} aria-labelledby="demo-personas-title" role="region">
      <div className="flex flex-col gap-1 px-5 pt-5 pb-3">
        <div className="flex flex-wrap items-center gap-2">
          <h2 id="demo-personas-title" className="text-lg font-semibold">
            {t("shellDemo.pickerTitle")}
          </h2>
          <span className="badge badge-neutral badge-sm">{t("common.demoBadge")}</span>
        </div>
        <p className="text-sm text-base-content/70">{t("shellDemo.pickerIntro")}</p>
      </div>
      {error && (
        <div className="px-5 pb-3">
          <FormError message={error} />
        </div>
      )}
      <ul className="flex flex-col border-t border-base-300">
        {demo.personas.map((persona) => (
          <li key={persona.id} className="border-b border-base-300 last:border-b-0">
            <button
              type="button"
              disabled={pendingId !== null}
              onClick={() => void signIn(persona)}
              className="flex min-h-16 w-full cursor-pointer items-center gap-3 px-5 py-3 text-start transition-colors last:rounded-b-box hover:bg-base-200 focus-visible:bg-base-200 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-primary disabled:cursor-default disabled:opacity-60"
            >
              <PersonaAvatar persona={persona} />
              <span className="flex min-w-0 flex-1 flex-col gap-0.5">
                <span className="flex flex-wrap items-center gap-x-2 gap-y-0.5">
                  <span className="font-semibold">{persona.displayName}</span>
                  <span className="badge badge-ghost badge-sm">{t(roleLabel[persona.role])}</span>
                </span>
                <span className="text-sm text-base-content/70">{t(personaHint[persona.kind])}</span>
              </span>
              {pendingId === persona.id ? (
                <span className="loading loading-spinner loading-sm flex-none" role="status" aria-label={t("common.loading")} />
              ) : (
                <span aria-hidden="true" className="flex-none text-base-content/50 rtl:-scale-x-100">
                  →
                </span>
              )}
            </button>
          </li>
        ))}
      </ul>
    </Card>
  );
}
