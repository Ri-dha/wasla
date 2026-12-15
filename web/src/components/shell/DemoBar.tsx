"use client";

import { useEffect, useRef, useState } from "react";
import { useI18n } from "@/i18n/I18nProvider";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { DemoPersona } from "@/lib/data";
import { dashboardFor, routes } from "@/lib/routes";
import { PersonaAvatar, roleLabel } from "./PersonaAvatar";
import { ChevronDownIcon, SwitchIcon } from "./shellIcons";

/**
 * The strip above the navigation in demo mode: says the data is a sample, who is signed in, and
 * lets the visitor switch account or put the data back. The [lang] layout renders it only when
 * NEXT_PUBLIC_WASLA_DEMO=true; without the demo data layer (`useAuth().demo`) it renders nothing.
 */
export function DemoBar() {
  const { t, tError, locale } = useI18n();
  const { demo, user, status } = useAuth();
  const menu = useRef<HTMLDetailsElement>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // A <details> menu stays open until told otherwise: close it on a click elsewhere or Escape.
  useEffect(() => {
    const close = (event: Event) => {
      const el = menu.current;
      if (!el?.open) return;
      if (event instanceof KeyboardEvent ? event.key === "Escape" : !el.contains(event.target as Node)) el.open = false;
    };
    document.addEventListener("click", close);
    document.addEventListener("keydown", close);
    return () => {
      document.removeEventListener("click", close);
      document.removeEventListener("keydown", close);
    };
  }, []);

  if (!demo) return null;

  const signedIn = status === "signedIn" && !!user;
  const current = signedIn ? demo.personas.find((p) => p.userId === user.id) : undefined;
  const signedInName = signedIn ? (current?.displayName ?? user.displayName ?? user.email ?? "") : "";

  async function switchTo(persona: DemoPersona) {
    if (!demo || busy) return;
    setBusy(true);
    setError(null);
    const result = await demo.signInAs(persona.id);
    if (result.ok) {
      // A full page load, so nothing the previous account loaded stays in memory.
      window.location.assign(dashboardFor(persona.role, locale));
    } else {
      setBusy(false);
      setError(tError(result.problem.code));
    }
  }

  async function reset() {
    if (!demo || busy) return;
    setBusy(true);
    await demo.reset();
    window.location.assign(routes.login(locale));
  }

  const askReset = () => {
    if (menu.current) menu.current.open = false;
    dialog.current?.showModal();
  };

  const barButton =
    "btn btn-ghost btn-sm min-h-11 border-0 font-medium text-neutral-content hover:bg-neutral-content/15 focus-visible:outline-neutral-content";

  return (
    <div role="region" aria-label={t("shellDemo.barLabel")} className="relative z-40 flex min-h-11 items-center gap-x-2 bg-neutral px-4 text-sm text-neutral-content sm:px-6">
      <p className="flex min-w-0 flex-1 items-center gap-2">
        <span className="badge badge-sm flex-none border-0 bg-neutral-content font-semibold text-neutral">{t("common.demoBadge")}</span>
        <span className="truncate text-neutral-content/80">
          <span className="sm:hidden">{t("shellDemo.barNoteShort")}</span>
          <span className="hidden sm:inline">{t("shellDemo.barNote")}</span>
        </span>
      </p>

      {error && (
        <span role="alert" className="hidden truncate text-warning md:inline">
          {error}
        </span>
      )}

      <details ref={menu} className="dropdown dropdown-end flex-none">
        <summary className={barButton} aria-label={signedIn ? t("shellDemo.switchAs", { name: signedInName }) : t("shellDemo.choose")}>
          <SwitchIcon width={16} height={16} />
          <span className="hidden max-w-48 truncate md:inline">{signedIn ? signedInName : t("shellDemo.choose")}</span>
          <span className="hidden sm:inline md:hidden">{signedIn ? t("shellDemo.switch") : t("shellDemo.choose")}</span>
          <ChevronDownIcon width={14} height={14} />
        </summary>
        <div className="dropdown-content z-50 mt-1 w-[min(20rem,calc(100vw-2rem))] rounded-box border border-base-300 bg-base-100 p-2 text-base-content shadow-lg">
          <p className="px-3 pt-1 pb-2 text-xs font-semibold text-base-content/70">
            {signedIn ? t("shellDemo.switch") : t("shellDemo.choose")}
          </p>
          <ul className="flex flex-col">
            {demo.personas.map((persona) => {
              const active = current?.id === persona.id;
              return (
                <li key={persona.id}>
                  <button
                    type="button"
                    disabled={busy}
                    aria-current={active ? "true" : undefined}
                    onClick={() => void switchTo(persona)}
                    className="flex min-h-11 w-full cursor-pointer items-center gap-3 rounded-lg px-3 py-1.5 text-start hover:bg-base-200 focus-visible:bg-base-200 disabled:cursor-default disabled:opacity-60 aria-[current]:bg-primary/10"
                  >
                    <PersonaAvatar persona={persona} size="sm" />
                    <span className="flex min-w-0 flex-1 flex-col">
                      <span className="truncate font-medium">{persona.displayName}</span>
                      <span className="truncate text-xs text-base-content/70">
                        {t(roleLabel[persona.role])} · <bdi dir="ltr">{persona.email}</bdi>
                      </span>
                    </span>
                    {active && <span className="badge badge-primary badge-soft badge-sm flex-none">{t("shellDemo.current")}</span>}
                  </button>
                </li>
              );
            })}
          </ul>
          <div className="mt-2 border-t border-base-300 pt-2 sm:hidden">
            <button type="button" className="btn btn-ghost btn-block min-h-11 justify-start font-medium" disabled={busy} onClick={askReset}>
              {t("shellDemo.reset")}
            </button>
          </div>
        </div>
      </details>

      <button type="button" className={`${barButton} hidden flex-none sm:inline-flex`} disabled={busy} onClick={askReset}>
        {t("shellDemo.reset")}
      </button>

      <dialog ref={dialog} className="modal" aria-labelledby="demo-reset-title">
        <div className="modal-box text-base text-base-content">
          <h2 id="demo-reset-title" className="text-lg font-semibold">
            {t("shellDemo.resetTitle")}
          </h2>
          <p className="py-3 text-base-content/70">{t("shellDemo.resetBody")}</p>
          <div className="modal-action">
            <button type="button" className="btn btn-ghost min-h-11" disabled={busy} onClick={() => dialog.current?.close()}>
              {t("shellCommon.cancel")}
            </button>
            <button type="button" className="btn btn-neutral min-h-11" disabled={busy} onClick={() => void reset()}>
              {busy && <span className="loading loading-spinner loading-sm" aria-hidden="true" />}
              {t("shellDemo.resetConfirm")}
            </button>
          </div>
        </div>
        <form method="dialog" className="modal-backdrop">
          <button type="submit">{t("shellCommon.close")}</button>
        </form>
      </dialog>
    </div>
  );
}
