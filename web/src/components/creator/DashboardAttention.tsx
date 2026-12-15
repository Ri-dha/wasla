"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { Money } from "@/components/shared/Money";
import { buttonVariants } from "@/components/ui/button";
import { useI18n } from "@/i18n/I18nProvider";
import { textOf, type AttentionItem } from "@/lib/data";
import { routes } from "@/lib/routes";
import { Avatar, BudgetRange, DotList, useDaysPhrase, useFormat } from "./common";

interface Row {
  title: string;
  detail: ReactNode[];
  action: string;
  href: string;
  primary?: boolean;
}

/** "Needs your attention": one sentence per item, built from its kind, with a link to where it is done. */
export function AttentionList({ items }: { items: AttentionItem[] }) {
  const { t, locale } = useI18n();
  const format = useFormat();
  const daysPhrase = useDaysPhrase();

  const rowOf = (item: AttentionItem): Row | null => {
    const actor = item.actor ? textOf(item.actor, "text", locale) : "";
    const campaign = item.campaign ? textOf(item.campaign, "text", locale) : null;
    const title = item.deliverableTitle ?? "";
    const date = item.dueDate ? format.day(item.dueDate) : "";
    switch (item.kind) {
      case "confirm_payment":
        return {
          title: t("creatorDashboard.attnConfirmPayment", { actor }),
          detail: [campaign, item.amount !== null && <Money amount={item.amount} />, t("creatorDashboard.attnConfirmPaymentHint")],
          action: t("creatorDashboard.attnConfirmPaymentAction"),
          href: item.dealId ? routes.dealWork(locale, item.dealId) : routes.payments(locale),
          primary: true,
        };
      case "deliverable_due":
        return {
          title: t("creatorDashboard.attnDeliverableDue", { title, date }),
          detail: [campaign, item.days !== null && daysPhrase(item.days)],
          action: t("creatorDashboard.attnDeliverableDueAction"),
          href: item.dealId ? routes.dealWork(locale, item.dealId) : routes.deals(locale),
        };
      case "changes_requested":
        return {
          title: t("creatorDashboard.attnChangesRequested", { actor, title }),
          detail: [campaign, date && t("creatorDashboard.attnDueOn", { date }), item.days !== null && daysPhrase(item.days)],
          action: t("creatorDashboard.attnChangesRequestedAction"),
          href: item.dealId ? routes.dealWork(locale, item.dealId) : routes.deals(locale),
        };
      case "invitation":
        return {
          title: t("creatorDashboard.attnInvitation", { actor }),
          detail: [
            campaign,
            (item.budgetMin !== null || item.budgetMax !== null) && <BudgetRange min={item.budgetMin} max={item.budgetMax} />,
            date && t("creatorCommon.replyBy", { date }),
          ],
          action: t("creatorDashboard.attnInvitationAction"),
          href: item.campaignId ? routes.campaign(locale, item.campaignId) : routes.applications(locale),
        };
      case "terms_changed":
        return {
          title: t("creatorDashboard.attnTermsChanged", { actor }),
          detail: [campaign],
          action: t("creatorDashboard.attnTermsChangedAction"),
          href: item.dealId ? routes.deal(locale, item.dealId) : routes.deals(locale),
        };
      default:
        // Kinds a creator is never sent (they belong to the brand's dashboard).
        return null;
    }
  };

  const rows = items.map((item) => ({ item, row: rowOf(item) })).filter((entry): entry is { item: AttentionItem; row: Row } => entry.row !== null);
  // One filled button at most: the first item that asks for it.
  const primaryId = rows.find((entry) => entry.row.primary)?.item.id;

  return (
    <ul className="list rounded-box border border-base-300 bg-base-100">
      {rows.map(({ item, row }) => (
        <li key={item.id} className="list-row flex flex-wrap items-center">
          <Avatar name={item.actor ? textOf(item.actor, "text", locale) : "?"} image={item.actorImage} shape="brand" />
          <div className="min-w-44 flex-1">
            <div className="font-semibold">{row.title}</div>
            <div className="text-sm text-base-content/70">
              <DotList items={row.detail} />
            </div>
          </div>
          <Link href={row.href} className={buttonVariants({ variant: item.id === primaryId ? "default" : "outline", size: "sm", className: "whitespace-nowrap max-[420px]:ms-14" })}>
            {row.action}
          </Link>
        </li>
      ))}
    </ul>
  );
}
