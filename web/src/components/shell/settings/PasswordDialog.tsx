"use client";

import { useId, useRef, useState, type FormEvent, type RefObject } from "react";
import { FormError } from "@/components/FormBits";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useI18n } from "@/i18n/I18nProvider";
import { getDataSource, isDemoMode } from "@/lib/data";
import { useAction } from "@/lib/data/hooks";

/** Change password: the current one and a new one of at least 8 characters. */
export function PasswordDialog({ dialogRef, onChanged }: { dialogRef: RefObject<HTMLDialogElement | null>; onChanged: () => void }) {
  const { t, tError } = useI18n();
  const ds = getDataSource();
  const id = useId();
  const form = useRef<HTMLFormElement>(null);
  const [tooShort, setTooShort] = useState(false);
  const change = useAction((input: { current: string; next: string }) => ds.settings.changePassword(input).then(() => true));

  const close = () => dialogRef.current?.close();

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const next = String(data.get("next") ?? "");
    setTooShort(next.length < 8);
    if (next.length < 8) return;
    const done = await change.run({ current: String(data.get("current") ?? ""), next });
    if (!done) return;
    form.current?.reset();
    close();
    onChanged();
  }

  const wrongCurrent = change.error?.code === "wrong_credentials";
  const message = tooShort
    ? t("shellSettings.passwordTooShort")
    : wrongCurrent
      ? t("shellSettings.passwordCurrentWrong")
      : change.error
        ? tError(change.error.code)
        : null;

  return (
    <dialog
      ref={dialogRef}
      className="modal"
      aria-labelledby={`${id}-title`}
      onClose={() => {
        form.current?.reset();
        setTooShort(false);
        change.clearError();
      }}
    >
      <div className="modal-box">
        <h2 id={`${id}-title`} className="text-lg font-semibold">
          {t("shellSettings.passwordTitle")}
        </h2>
        <form ref={form} onSubmit={onSubmit} className="mt-4 flex flex-col gap-4" noValidate>
          <FormError message={message} />
          <div className="space-y-2">
            <Label htmlFor={`${id}-current`}>{t("shellSettings.passwordCurrent")}</Label>
            <Input id={`${id}-current`} name="current" type="password" autoComplete="current-password" dir="ltr" aria-invalid={wrongCurrent} required />
          </div>
          <div className="space-y-2">
            <Label htmlFor={`${id}-next`}>{t("shellSettings.passwordNew")}</Label>
            <Input
              id={`${id}-next`}
              name="next"
              type="password"
              autoComplete="new-password"
              dir="ltr"
              minLength={8}
              aria-invalid={tooShort || change.error?.code === "validation"}
              aria-describedby={`${id}-hint`}
              required
            />
            <p id={`${id}-hint`} className="text-sm text-base-content/70">
              {t("auth.passwordHint")}
            </p>
          </div>
          {isDemoMode && <p className="rounded-box bg-base-200 p-3 text-sm text-base-content/70">{t("shellSettings.passwordDemoNote")}</p>}
          <div className="modal-action mt-0">
            <Button variant="ghost" onClick={close}>
              {t("shellCommon.cancel")}
            </Button>
            <Button type="submit" disabled={change.pending}>
              {change.pending ? t("common.loading") : t("shellSettings.passwordSubmit")}
            </Button>
          </div>
        </form>
      </div>
      <form method="dialog" className="modal-backdrop">
        <button type="submit">{t("shellCommon.close")}</button>
      </form>
    </dialog>
  );
}
