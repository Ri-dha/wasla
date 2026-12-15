"use client";

import { useI18n } from "@/i18n/I18nProvider";

/**
 * The strip above the navigation in demo mode. The [lang] layout renders it only when
 * NEXT_PUBLIC_WASLA_DEMO=true, so it never has to check the flag itself.
 */
export function DemoBar() {
  const { t } = useI18n();
  return (
    <div role="note" className="bg-neutral px-4 py-1 text-center text-xs font-semibold text-neutral-content sm:px-6">
      {t("common.demoBadge")}
    </div>
  );
}
