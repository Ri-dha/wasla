"use client";

import { Card } from "@/components/ui/card";
import { useI18n } from "@/i18n/I18nProvider";
import { formatIqd } from "@/lib/money";
import type { ContractTerms, DealDetail, TermsChange } from "@/lib/data";
import { cn } from "@/lib/utils";
import { partyNames, useDealFormat } from "./format";

/** One sentence per change, e.g. "Price IQD 1,300,000 to IQD 1,500,000". */
export function useChangeText() {
  const { t, locale } = useI18n();
  const format = useDealFormat();
  return (change: TermsChange): string => {
    switch (change.field) {
      case "price":
        return t("dealsTerms.changePrice", {
          from: formatIqd(Number(change.from), locale),
          to: formatIqd(Number(change.to), locale),
        });
      case "revisions":
        return t("dealsTerms.changeRevisions", {
          from: format.count(Number(change.from)),
          to: format.count(Number(change.to)),
        });
      case "usageRights":
        return t("dealsTerms.changeUsageRights", {
          to: t(`dealsTerms.rights_${change.to as "organic_repost_3m" | "paid_ads_3m" | "creator_only"}`),
        });
      case "deliverables":
        return t("dealsTerms.changeDeliverables", {
          from: format.count(Number(change.from)),
          to: format.count(Number(change.to)),
        });
      case "deliverableDueDate":
        return t("dealsTerms.changeDueDate", { title: `\u2068${change.subject ?? ""}\u2069`, date: format.day(String(change.to)) });
      case "payments":
        return t("dealsTerms.changePayments");
    }
  };
}

/** Who wrote a version: one of the two sides, or the application it was created from. */
export function useEditorName(deal: DealDetail) {
  const { t, locale } = useI18n();
  const names = partyNames(deal, locale);
  return (terms: ContractTerms) => (terms.editedBy === "system" ? t("dealsTerms.fromApplication") : names[terms.editedBy]);
}

export function AcceptancePanel({ deal }: { deal: DealDetail }) {
  const { t, locale } = useI18n();
  const format = useDealFormat();
  const names = partyNames(deal, locale);
  const { terms } = deal;
  const rows = [
    { party: "creator" as const, name: names.creator, at: terms.acceptedByCreatorAt },
    { party: "brand" as const, name: names.brand, at: terms.acceptedByBrandAt },
  ];
  return (
    <Card className="gap-3">
      <h2 className="text-lg font-semibold">{t("dealsTerms.whoAccepted")}</h2>
      <ul className="flex flex-col gap-2">
        {rows.map((row) => (
          <li key={row.party} className="flex flex-wrap items-center justify-between gap-2">
            <span>
              {row.name}
              {deal.viewerParty === row.party && <span className="text-base-content/70"> {t("dealsTerms.you")}</span>}
            </span>
            {row.at ? (
              <span className="badge badge-success badge-soft whitespace-nowrap">
                {t("dealsTerms.acceptedVersion", { version: format.count(terms.version) })}
              </span>
            ) : (
              <span className="badge badge-ghost whitespace-nowrap">{t("dealsTerms.notYet")}</span>
            )}
          </li>
        ))}
      </ul>
      {terms.lockedAt && (
        <p className="text-sm text-base-content/70">{t("dealsTerms.lockedOn", { date: format.day(terms.lockedAt) })}</p>
      )}
    </Card>
  );
}

export function VersionHistory({ deal }: { deal: DealDetail }) {
  const { t } = useI18n();
  const format = useDealFormat();
  const changeText = useChangeText();
  const editorName = useEditorName(deal);
  const versions = deal.versions;
  return (
    <Card className="gap-3">
      <h2 className="text-lg font-semibold">{t("dealsTerms.versionHistory")}</h2>
      <ul className="timeline timeline-vertical timeline-compact">
        {versions.map((version, index) => (
          <li key={version.id}>
            {index > 0 && <hr />}
            <div className="timeline-middle">
              <span className={cn("status", index === 0 && "status-primary")} />
            </div>
            <div className="timeline-end py-1.5 text-sm">
              <strong>{t("dealsTerms.versionN", { version: format.count(version.version) })}</strong> · {editorName(version)} ·{" "}
              {format.day(version.createdAt)}
              {version.changes.length > 0 && (
                <span className="block text-base-content/70">{version.changes.map(changeText).join(t("dealsTerms.listSeparator"))}</span>
              )}
            </div>
            {index < versions.length - 1 && <hr />}
          </li>
        ))}
      </ul>
    </Card>
  );
}
