"use client";

import { useState } from "react";
import { CheckIcon } from "@/components/shared/icons";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, type CreatorProfile } from "@/lib/data";
import { useAction } from "@/lib/data/hooks";
import { routes } from "@/lib/routes";
import { ErrorNotice, Notice, useCopy } from "./common";

/** The public link: switch it on or off, and copy it. */
export function EditorPublicLink({ profile, onChanged }: { profile: CreatorProfile; onChanged: () => Promise<void> }) {
  const { t, locale } = useI18n();
  const ds = getDataSource();
  const { state: copyState, copy } = useCopy();
  const [changed, setChanged] = useState<"on" | "off" | null>(null);
  const path = routes.creator(locale, profile.publicHandle);
  // This section only renders in the browser, after the profile has loaded.
  const host = typeof window === "undefined" ? "" : window.location.host;

  const toggle = useAction(async (enabled: boolean) => {
    await ds.profiles.setPublicProfile(enabled);
    await onChanged();
    setChanged(enabled ? "on" : "off");
  });

  return (
    <Card className="gap-4 p-5 sm:p-7">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div className="min-w-0">
          <h2 className="text-xl font-semibold">{t("creatorEdit.linkTitle")}</h2>
          <p className="text-sm break-all text-base-content/70">
            <bdi dir="ltr">
              {host}
              {path}
            </bdi>
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-4">
          <label className="flex min-h-11 cursor-pointer items-center gap-2">
            <input
              type="checkbox"
              className="toggle toggle-primary"
              checked={profile.publicProfileEnabled}
              disabled={toggle.pending}
              onChange={(event) => {
                setChanged(null);
                void toggle.run(event.target.checked);
              }}
            />
            {t("creatorEdit.linkToggle")}
          </label>
          <Button variant="outline" size="sm" disabled={!profile.publicProfileEnabled} onClick={() => copy(`${window.location.origin}${path}`)}>
            {copyState === "copied" && <CheckIcon width={16} height={16} />}
            {copyState === "copied" ? t("creatorCommon.linkCopied") : t("creatorEdit.linkCopy")}
          </Button>
        </div>
      </div>
      <div aria-live="polite" className="flex flex-col gap-2 empty:hidden">
        {copyState === "failed" && <Notice tone="error">{t("creatorCommon.copyFailed")}</Notice>}
        {changed && <Notice>{changed === "on" ? t("creatorEdit.linkOn") : t("creatorEdit.linkOff")}</Notice>}
        <ErrorNotice error={toggle.error} />
      </div>
      {!profile.publicProfileEnabled && <p className="text-sm text-base-content/70">{t("creatorEdit.linkOffHint")}</p>}
    </Card>
  );
}
