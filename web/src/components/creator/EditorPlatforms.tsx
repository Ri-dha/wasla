"use client";

import { useEffect, useId, useState, type FormEvent } from "react";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { LOCALE_COOKIE } from "@/i18n/config";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, isDemoMode, type Platform, type SocialAccountView, type SocialSignIn } from "@/lib/data";
import { useAction, useData } from "@/lib/data/hooks";
import { useCreatorStats } from "@/lib/data/platforms";
import { cn } from "@/lib/utils";
import { Dialog, DotList, ErrorNotice, LoadingBlocks, Notice, PLATFORMS, platformKey, useFormat } from "./common";

type Done = { kind: "connected" | "reconnected" | "disconnected" | "connected_live"; platform: Platform };

const RETURN_ERRORS = ["invalid_state", "already_connected", "account_taken", "account_mismatch", "platform_unavailable", "cancelled"] as const;
type ReturnError = (typeof RETURN_ERRORS)[number] | "generic";

/** How a platform sign-in ended, as `routes.profilePlatforms` wrote it into the address. */
function readReturn(): { platform: Platform; outcome: "connected" | ReturnError } | null {
  if (typeof window === "undefined") return null;
  const query = new URLSearchParams(window.location.search);
  const platform = PLATFORMS.find((p) => p === query.get("platform"));
  const outcome = query.get("connect");
  if (!platform || !outcome) return null;
  if (outcome === "connected") return { platform, outcome };
  return { platform, outcome: RETURN_ERRORS.find((code) => code === outcome) ?? "generic" };
}

/**
 * "Connected platforms": connect, refresh a stale one, or disconnect (after a confirmation). With
 * the API, connecting leaves for the platform's own sign-in and comes back here with the outcome
 * in the address; only platforms the API can connect are offered.
 */
export function EditorPlatforms({ defaultHandle, onChanged }: { defaultHandle: string; onChanged: () => Promise<void> }) {
  const { t, tError, locale } = useI18n();
  const format = useFormat();
  const ds = getDataSource();
  const accounts = useData("my-social-accounts", () => ds.social.list(), []);
  const stats = useCreatorStats();
  const canConnect = (platform: Platform) => stats.platforms.some((option) => option.platform === platform);
  const [connecting, setConnecting] = useState<Platform | null>(null);
  const [handle, setHandle] = useState(defaultHandle);
  const [disconnecting, setDisconnecting] = useState<SocialAccountView | null>(null);
  const [returned] = useState(readReturn);
  const [done, setDone] = useState<Done | null>(returned?.outcome === "connected" ? { kind: "connected_live", platform: returned.platform } : null);
  const [failed, setFailed] = useState(returned && returned.outcome !== "connected" ? { platform: returned.platform, code: returned.outcome } : null);
  const [leavingFor, setLeavingFor] = useState<Platform | null>(null);
  const handleId = useId();

  // The outcome is shown once: a reload or a shared link should not repeat it.
  useEffect(() => {
    if (returned) window.history.replaceState(null, "", `${window.location.pathname}#platforms`);
  }, [returned]);

  const after = async (result: Done) => {
    await Promise.all([accounts.reload(), onChanged()]);
    setDone(result);
  };
  /** True when the browser is on its way to the platform's sign-in; the page is about to go. */
  const leaves = (platform: Platform, result: SocialAccountView | SocialSignIn): result is SocialSignIn => {
    if (!("authorizeUrl" in result)) return false;
    setLeavingFor(platform);
    // The platform sends the browser back to an address without a language: come back in this one.
    document.cookie = `${LOCALE_COOKIE}=${locale}; path=/; max-age=31536000; samesite=lax`;
    window.location.assign(result.authorizeUrl);
    return true;
  };
  const connect = useAction(async (platform: Platform, as: string) => {
    if (leaves(platform, await ds.social.connect(platform, as))) return;
    setConnecting(null);
    await after({ kind: "connected", platform });
  });
  const reconnect = useAction(async (account: SocialAccountView) => {
    if (leaves(account.platform, await ds.social.reconnect(account.id))) return;
    await after({ kind: "reconnected", platform: account.platform });
  });
  const disconnect = useAction(async (account: SocialAccountView) => {
    await ds.social.disconnect(account.id);
    setDisconnecting(null);
    await after({ kind: "disconnected", platform: account.platform });
  });
  const busy = connect.pending || reconnect.pending || disconnect.pending || leavingFor !== null;
  const clearOutcome = () => {
    setDone(null);
    setFailed(null);
  };
  // No platform can be connected and nothing is connected: the section says so, as before platforms existed.
  const unavailable = !isDemoMode && stats.ready && !stats.on && accounts.data?.length === 0;

  const submitConnect = (event: FormEvent) => {
    event.preventDefault();
    if (connecting) void connect.run(connecting, handle);
  };

  return (
    <Card id="platforms" className="scroll-mt-24 gap-4 p-5 sm:p-7">
      <div>
        <h2 className="text-xl font-semibold">{t("creatorEdit.platformsTitle")}</h2>
        <p className="text-sm text-base-content/70">{t("creatorEdit.platformsIntro")}</p>
      </div>

      {!accounts.data || !stats.ready ? (
        accounts.loading || !accounts.error ? (
          <LoadingBlocks rows={2} />
        ) : accounts.error.code === "not_implemented" ? (
          <Notice tone="info">{tError("not_implemented")}</Notice>
        ) : (
          <ErrorNotice error={accounts.error} />
        )
      ) : unavailable ? (
        <Notice tone="info">{tError("not_implemented")}</Notice>
      ) : (
        PLATFORMS.map((platform) => {
          const account = accounts.data!.find((a) => a.platform === platform);
          const name = t(platformKey(platform));
          if (!account) {
            if (!canConnect(platform)) return null;
            return (
              <div key={platform} className="flex flex-wrap items-center justify-between gap-3 rounded-box border border-dashed border-base-300 p-4">
                <div className="min-w-0 flex-[1_1_260px]">
                  <h3 className="font-semibold">{name}</h3>
                  <p className="text-sm text-base-content/70">
                    {t("creatorEdit.notConnected")} {t(`creatorEdit.shows_${platform}`)}
                  </p>
                </div>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={busy}
                  onClick={() => {
                    clearOutcome();
                    connect.clearError();
                    if (!isDemoMode) return void connect.run(platform, "");
                    setHandle(defaultHandle);
                    setConnecting(platform);
                  }}
                >
                  {leavingFor === platform && <span className="loading loading-spinner loading-xs" />}
                  {t("creatorEdit.connectPlatform", { platform: name })}
                </Button>
              </div>
            );
          }
          const off = account.status !== "connected";
          const needsCare = off || account.stale;
          const when = account.lastSyncedAt;
          return (
            <div
              key={platform}
              className={cn("flex flex-wrap items-center justify-between gap-3 rounded-box border p-4", needsCare ? "border-warning bg-warning/10" : "border-base-300")}
            >
              <div className="min-w-0 flex-[1_1_260px]">
                <div className="flex flex-wrap items-center gap-2">
                  <h3 className="font-semibold">{name}</h3>
                  {off ? (
                    <span className="badge badge-soft badge-warning">{t("creatorEdit.disconnectedBadge")}</span>
                  ) : account.stale ? (
                    <span className="badge badge-soft badge-warning">{t("creatorEdit.staleBadge", { days: format.number(account.ageDays ?? 0) })}</span>
                  ) : (
                    <span className="badge badge-soft badge-success">{t("creatorEdit.connectedBadge")}</span>
                  )}
                </div>
                <p className="text-sm text-base-content/70">
                  <DotList
                    items={[
                      <bdi key="handle" dir="ltr">
                        {account.handle}
                      </bdi>,
                      needsCare
                        ? t(off ? "creatorEdit.disconnectedBody" : "creatorEdit.staleBody", { platform: name })
                        : account.latest &&
                          t(platform === "youtube" ? "creatorEdit.subscribersCount" : "creatorEdit.followersCount", { count: format.number(account.latest.followers) }),
                      !needsCare &&
                        when &&
                        (account.ageDays === 0
                          ? t("creatorEdit.updatedTodayAt", { time: format.time(when) })
                          : t("creatorEdit.updatedOn", { date: format.day(when) })),
                    ]}
                  />
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                {needsCare && canConnect(platform) && (
                  <Button
                    size="sm"
                    disabled={busy}
                    onClick={() => {
                      clearOutcome();
                      void reconnect.run(account);
                    }}
                  >
                    {(reconnect.pending || leavingFor === platform) && <span className="loading loading-spinner loading-xs" />}
                    {t("creatorCommon.reconnect")}
                    <span className="sr-only">{name}</span>
                  </Button>
                )}
                <Button
                  variant="ghost"
                  size="sm"
                  disabled={busy}
                  onClick={() => {
                    clearOutcome();
                    disconnect.clearError();
                    setDisconnecting(account);
                  }}
                >
                  {t("creatorEdit.disconnect")}
                  <span className="sr-only">{name}</span>
                </Button>
              </div>
            </div>
          );
        })
      )}

      {leavingFor && <Notice tone="info">{t("creatorEdit.redirecting", { platform: t(platformKey(leavingFor)) })}</Notice>}
      {done && <Notice>{t(`creatorEdit.done_${done.kind}`, { platform: t(platformKey(done.platform)) })}</Notice>}
      {failed && <Notice tone="warning">{t(`creatorEdit.connectError_${failed.code}`, { platform: t(platformKey(failed.platform)) })}</Notice>}
      <ErrorNotice error={reconnect.error} />
      {!isDemoMode && <ErrorNotice error={connect.error} />}
      <p className="text-sm text-base-content/70">{t("creatorEdit.platformsNote")}</p>

      <Dialog open={connecting !== null} onClose={() => setConnecting(null)} title={connecting ? t("creatorEdit.connectTitle", { platform: t(platformKey(connecting)) }) : ""}>
        <form onSubmit={submitConnect} className="flex flex-col gap-4">
          <p className="text-sm text-base-content/70">{t("creatorEdit.connectBody")}</p>
          <div className="space-y-2">
            <Label htmlFor={handleId}>{t("creatorEdit.connectHandle")}</Label>
            <Input id={handleId} dir="ltr" value={handle} maxLength={40} onChange={(event) => setHandle(event.target.value)} />
          </div>
          <ErrorNotice error={connect.error} />
          <div className="modal-action mt-0 flex-wrap">
            <Button variant="ghost" onClick={() => setConnecting(null)}>
              {t("creatorCommon.cancel")}
            </Button>
            <Button type="submit" disabled={connect.pending}>
              {connect.pending && <span className="loading loading-spinner loading-xs" />}
              {t("creatorEdit.connectConfirm")}
            </Button>
          </div>
        </form>
      </Dialog>

      <Dialog
        open={disconnecting !== null}
        onClose={() => setDisconnecting(null)}
        title={disconnecting ? t("creatorEdit.disconnectTitle", { platform: t(platformKey(disconnecting.platform)) }) : ""}
        actions={
          <>
            <Button variant="ghost" onClick={() => setDisconnecting(null)}>
              {t("creatorCommon.cancel")}
            </Button>
            <Button variant="danger" disabled={disconnect.pending} onClick={() => disconnecting && void disconnect.run(disconnecting)}>
              {disconnect.pending && <span className="loading loading-spinner loading-xs" />}
              {t("creatorEdit.disconnect")}
            </Button>
          </>
        }
      >
        <p className="text-sm text-base-content/70">{t("creatorEdit.disconnectBody")}</p>
        <ErrorNotice error={disconnect.error} />
      </Dialog>
    </Card>
  );
}
